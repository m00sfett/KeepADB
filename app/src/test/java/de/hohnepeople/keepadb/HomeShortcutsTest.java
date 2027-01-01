package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import de.hohnepeople.keepadb.ui.KeepADBSwitchRow;

/** #1465, AK-03: the shortcut list, its tiles on Home and its editor in the settings. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h800dp-mdpi")
public class HomeShortcutsTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private static final List<String> DEFAULTS = List.of("timer", "protection", "pair_pc");
    private static final String HOST = "192.0.2.10";

    private final KeepADBForceTestSupport.TestClock clock = new KeepADBForceTestSupport.TestClock();
    private Application app;
    private KeepADBFakeSettingsGateway gateway;
    private Activity activity;
    private FrameLayout container;
    private HomeShortcutsSection section;
    private int changes;
    private ActivityController<SettingsActivity> settings;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        prefs().edit().putString("register_webhook_url", "https://example.com/hook").commit();
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBTimer.setClockForTesting(clock);
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(worker -> { });
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
    }

    @After
    public void tearDown() {
        if (settings != null) settings.pause().stop().destroy();
        KeepADBTimer.resetForTesting();
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(null);
        KeepADBEndpointCoordinator.seedEndpointForTesting(null, 0, 0);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting(app);
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private void store(String raw) {
        prefs().edit().putString("home_shortcuts", raw).commit();
    }

    private List<String> selected() {
        return HomeShortcuts.selected(app).stream().map(s -> s.id).collect(Collectors.toList());
    }

    // The stored list

    @Test
    public void anUnsetListIsTheDefaultAndReadingStoresNothing() {
        assertEquals(DEFAULTS, selected());
        assertFalse(prefs().contains("home_shortcuts"));
    }

    @Test
    public void aListTheUserEmptiedStaysEmpty() {
        store("");
        assertEquals(List.of(), selected());
        for (HomeShortcut shortcut : HomeShortcut.values()) {
            assertFalse(HomeShortcuts.contains(app, shortcut.id));
        }
    }

    @Test
    public void removingTheLastShortcutIsNotTheDefault() {
        for (HomeShortcut shortcut : List.of(HomeShortcut.TIMER, HomeShortcut.PROTECTION,
                HomeShortcut.PAIR_PC)) {
            HomeShortcuts.remove(app, shortcut);
        }
        assertEquals(List.of(), selected());
        assertEquals("", prefs().getString("home_shortcuts", null));
    }

    @Test
    public void zeroToThreeAreKeptInOrderAndAFourthIsRejected() {
        store("");
        assertTrue(HomeShortcuts.add(app, HomeShortcut.WEBHOOK));
        assertEquals(List.of("webhook"), selected());
        assertTrue(HomeShortcuts.add(app, HomeShortcut.TIMER));
        assertFalse("already there", HomeShortcuts.add(app, HomeShortcut.TIMER));
        assertTrue(HomeShortcuts.add(app, HomeShortcut.DIAGNOSTICS));
        assertFalse("a fourth", HomeShortcuts.add(app, HomeShortcut.PROTECTION));
        assertEquals(List.of("webhook", "timer", "diagnostics"), selected());
        assertEquals("webhook,timer,diagnostics", prefs().getString("home_shortcuts", null));
    }

    @Test
    public void movingSwapsWithTheNeighbourAndStopsAtTheEnds() {
        HomeShortcuts.move(app, HomeShortcut.PAIR_PC, -1);
        assertEquals(List.of("timer", "pair_pc", "protection"), selected());
        HomeShortcuts.move(app, HomeShortcut.TIMER, 1);
        assertEquals(List.of("pair_pc", "timer", "protection"), selected());
        HomeShortcuts.move(app, HomeShortcut.PAIR_PC, -1);
        HomeShortcuts.move(app, HomeShortcut.PROTECTION, 1);
        HomeShortcuts.move(app, HomeShortcut.WEBHOOK, -1);
        assertEquals(List.of("pair_pc", "timer", "protection"), selected());
    }

    @Test
    public void unknownAndRepeatedIdsAreSkippedAndTheRestIsCapped() {
        store("gone,, timer,webhook,webhook,,TIMER,diagnostics,protection,pair_pc");
        assertEquals(List.of("timer", "webhook", "diagnostics"), selected());
        store(",,;%00");
        assertEquals(List.of(), selected());
    }

    @Test
    public void restoringBringsTheDefaultBack() {
        store("webhook");
        KeepADBPreferences.restoreDefaultHomeShortcuts(app);
        assertEquals(DEFAULTS, selected());
    }

    @Test
    public void homeCanAskWhatIsShown() {
        assertTrue(HomeShortcuts.contains(app, "timer"));
        assertFalse(HomeShortcuts.contains(app, "diagnostics"));
        store("diagnostics");
        assertFalse(HomeShortcuts.contains(app, "timer"));
        assertTrue(HomeShortcuts.contains(app, "diagnostics"));
        assertFalse(HomeShortcuts.contains(app, "gone"));
    }

    /** D-3: a TV has no use for copying a command. */
    @Test
    @Config(qualifiers = "television")
    public void aTvOffersNoCommandToCopy() {
        store("copy_command,timer");
        assertEquals(List.of("timer"), selected());
        assertFalse(HomeShortcuts.offered(app).contains(HomeShortcut.COPY_COMMAND));
    }

    @Test
    public void everyShortcutHasItsOwnIdNameAndIcon() {
        assertEquals(List.of("timer", "protection", "pair_pc", "diagnostics", "webhook",
                "app_guide", "automation", "copy_command"), HomeShortcuts.offered(app).stream().map(s -> s.id)
                .collect(Collectors.toList()));
        HomeShortcut[] all = HomeShortcut.values();
        assertEquals(all.length, java.util.Arrays.stream(all).map(s -> s.iconRes).distinct().count());
        assertEquals(all.length, java.util.Arrays.stream(all).map(s -> app.getString(s.titleRes))
                .distinct().count());
    }

    @Test
    public void webhookRequiresAValidUrlAndDisappearsWhenItIsRemoved() {
        store("timer,webhook,diagnostics");
        assertEquals(List.of("timer", "webhook", "diagnostics"), selected());
        showSection();
        assertEquals("Webhook", tile(1).getText().toString());
        SettingsActivity screen = openEditor();
        HomeShortcutsEditor editor = new HomeShortcutsEditor(screen);
        editor.refresh();
        prefs().edit().remove("register_webhook_url").commit();
        section.refresh();
        assertEquals(2, all(container, Button.class).size());
        assertEquals("Diagnostics", tile(1).getText().toString());
        assertEquals(List.of("timer", "diagnostics"), selected());
        assertFalse(HomeShortcuts.offered(app).contains(HomeShortcut.WEBHOOK));
        assertEquals("timer,webhook,diagnostics", KeepADBPreferences.getHomeShortcuts(app));
        editor.refresh();
        assertNull(screen.findViewById(R.id.settings_home_shortcuts).findViewWithTag("shortcut:webhook"));
        prefs().edit().putString("register_webhook_url", "invalid").commit();
        assertFalse(HomeShortcuts.offered(app).contains(HomeShortcut.WEBHOOK));
        prefs().edit().putString("register_webhook_url", "https://example.com/hook").commit();
        assertEquals(List.of("timer", "webhook", "diagnostics"), selected());
        editor.refresh();
        assertNotNull(screen.findViewById(R.id.settings_home_shortcuts).findViewWithTag("shortcut:webhook"));
    }

    @Test
    public void hiddenWebhookSurvivesEditsWhenThereIsRoom() {
        store("timer,webhook,diagnostics");
        prefs().edit().remove("register_webhook_url").commit();
        HomeShortcuts.move(app, HomeShortcut.DIAGNOSTICS, -1);
        assertEquals("diagnostics,webhook,timer", prefs().getString("home_shortcuts", null));
        HomeShortcuts.remove(app, HomeShortcut.TIMER);
        assertTrue(HomeShortcuts.add(app, HomeShortcut.PROTECTION));
        prefs().edit().putString("register_webhook_url", "https://example.com/hook").commit();
        assertEquals(List.of("diagnostics", "webhook", "protection"), selected());
        assertFalse(HomeShortcuts.add(app, HomeShortcut.WEBHOOK));
        assertFalse(HomeShortcuts.add(app, HomeShortcut.TIMER));
    }

    @Test
    public void restoringTheUrlNeverDisplacesThreeExplicitlyChosenShortcuts() {
        store("timer,webhook,diagnostics");
        prefs().edit().remove("register_webhook_url").commit();
        SettingsActivity screen = openEditor();
        tap(screen, "shortcut:protection");
        assertEquals(List.of("timer", "diagnostics", "protection"), selected());

        prefs().edit().putString("register_webhook_url", "https://example.com/hook").commit();
        screen.refresh();
        assertEquals(List.of("timer", "diagnostics", "protection"), selected());
        assertFalse(control(screen, "shortcut:webhook").isEnabled());
        tap(screen, "shortcut:diagnostics");
        tap(screen, "shortcut:webhook");
        assertEquals(List.of("timer", "protection", "webhook"), selected());
    }

    @Test
    public void setupStorePreservesHiddenWebhookWhenThereIsRoom() {
        store("timer,webhook");
        prefs().edit().remove("register_webhook_url").commit();
        HomeShortcuts.store(app, List.of(HomeShortcut.TIMER, HomeShortcut.DIAGNOSTICS));
        prefs().edit().putString("register_webhook_url", "https://example.com/hook").commit();
        assertEquals(List.of("timer", "webhook", "diagnostics"), selected());
    }

    // The tiles on Home

    private void showSection() {
        if (activity == null) {
            activity = Robolectric.buildActivity(Activity.class).setup().get();
            activity.setTheme(R.style.Theme_KeepADB);
        }
        container = new FrameLayout(activity);
        activity.setContentView(container);
        section = new HomeShortcutsSection(activity, container, () -> changes++);
        section.refresh();
        ShadowLooper.idleMainLooper();
    }

    private static <T extends View> void collect(View view, Class<T> type, List<T> out) {
        if (type.isInstance(view)) out.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, out);
        }
    }

    private static <T extends View> List<T> all(View root, Class<T> type) {
        List<T> out = new ArrayList<>();
        collect(root, type, out);
        return out;
    }

    private Button tile(int index) {
        return all(container, Button.class).get(index);
    }

    private Button only(String id) {
        store(id);
        showSection();
        assertEquals(1, all(container, Button.class).size());
        return tile(0);
    }

    private static String spoken(View view) {
        return view.getContentDescription().toString();
    }

    private String startedDestination() {
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("something opened", intent);
        assertEquals(SettingsActivity.class.getName(), intent.getComponent().getClassName());
        return intent.getStringExtra(SettingsActivity.EXTRA_ENTRY);
    }

    private static String lastToast() {
        ShadowLooper.idleMainLooper();
        return ShadowToast.getTextOfLatestToast();
    }

    @Test
    public void theTilesFollowTheChosenOrderWithReadableReachableControls() {
        showSection();
        List<Button> tiles = all(container, Button.class);
        assertEquals(3, tiles.size());
        assertEquals("Timer · 1 h", tiles.get(0).getText().toString());
        assertEquals("Protection", tiles.get(1).getText().toString());
        assertEquals("Pair a PC", tiles.get(2).getText().toString());
        for (Button tile : tiles) {
            assertTrue("48 dp high", tile.getHeight() >= 48);
            assertTrue("48 dp wide", tile.getWidth() >= 48);
            assertTrue("14 sp", tile.getTextSize() >= 14f);
            assertEquals("24 dp icon", 24, tile.getCompoundDrawables()[1].getBounds().width());
            assertEquals("one row of equal height", tiles.get(0).getHeight(), tile.getHeight());
            assertFalse(spoken(tile).isEmpty());
        }
        assertTrue("side by side", tiles.get(1).getLeft() >= tiles.get(0).getRight());
    }

    /** D-2. */
    @Test
    public void largeTextTurnsTheTilesIntoRows() {
        RuntimeEnvironment.setFontScale(2f);
        showSection();
        List<Button> tiles = all(container, Button.class);
        assertTrue("one below the other", tiles.get(1).getTop() >= tiles.get(0).getBottom());
        assertEquals("full width", container.getWidth(), tiles.get(0).getWidth());
        assertNull("the icon is no longer above the text", tiles.get(0).getCompoundDrawables()[1]);
        assertNotNull(tiles.get(0).getCompoundDrawablesRelative()[0]);
    }

    @Test
    public void withoutShortcutsTheSectionOffersToAddOne() {
        store("");
        showSection();
        Button add = tile(0);
        assertEquals(1, all(container, Button.class).size());
        assertEquals("Add action", add.getText().toString());
        add.performClick();
        assertEquals("home.shortcuts", startedDestination());
    }

    @Test
    public void refreshFollowsAChangedSelectionAndOtherwiseKeepsTheTiles() {
        showSection();
        Button first = tile(0);
        KeepADBPreferences.setTimerDefaultDuration(app, KeepADBTimer.Duration.MINUTES_15);
        section.refresh();
        assertSame("the screen reader keeps its place", first, tile(0));
        assertEquals("Timer · 15 min", first.getText().toString());
        store("");
        section.refresh();
        assertEquals("Add action", tile(0).getText().toString());
        store("webhook,timer");
        section.refresh();
        assertEquals("Webhook", tile(0).getText().toString());
        assertEquals(2, all(container, Button.class).size());
    }

    // H-5: the timer

    @Test
    public void theIdleTimerNamesTheStoredDurationAndStartsIt() {
        KeepADBPreferences.setTimerDefaultDuration(app, KeepADBTimer.Duration.HOURS_2);
        Button tile = only("timer");
        assertEquals("Timer · 2 h", tile.getText().toString());
        assertTrue(spoken(tile), spoken(tile).contains("2 h") && spoken(tile).contains("Wifi-ADB"));
        tile.performClick();
        assertEquals(List.of(true), gateway.writes);
        assertEquals(2 * 3_600_000L, KeepADBTimer.status(app).remainingMs);
        assertNull("no page opens", shadowOf(activity).getNextStartedActivity());
        assertEquals("the tile counts down at once", "Timer · 2 h 0 min left", tile.getText().toString());
        assertEquals("Home redraws", 1, changes);
    }

    @Test
    public void theRunningTimerShowsTheTimeLeftAndOpensItsPageWithoutTouchingTheDeadline() {
        KeepADBTimer.start(app, KeepADBTimer.Duration.MINUTES_30, "test");
        Button tile = only("timer");
        assertEquals("Timer · 30 min left", tile.getText().toString());
        clock.advance(10 * 60_000L);
        section.refresh();
        assertEquals("Timer · 20 min left", tile.getText().toString());
        assertTrue(spoken(tile), spoken(tile).contains("20 min"));
        String stored = prefs().getString("timer_state", null);
        long endsAt = KeepADBTimer.status(app).endsAtWallMs;
        int writes = gateway.writes.size();
        tile.performClick();
        tile.performClick();
        assertEquals("timer", startedDestination());
        assertNotNull(stored);
        assertEquals(stored, prefs().getString("timer_state", null));
        assertEquals(endsAt, KeepADBTimer.status(app).endsAtWallMs);
        assertEquals(writes, gateway.writes.size());
    }

    @Test
    public void aTimerStartedElsewhereSinceTheLastRedrawIsNotReplaced() {
        Button tile = only("timer");
        KeepADBTimer.start(app, KeepADBTimer.Duration.MINUTES_15, "test");
        tile.performClick();
        assertEquals("timer", startedDestination());
        assertEquals(15 * 60_000L, KeepADBTimer.status(app).remainingMs);
    }

    /** The tile still promised to open a page, so it must not switch Wifi-ADB on instead. */
    @Test
    public void aTapOnATimerThatJustEndedStartsNoNewOne() {
        KeepADBTimer.start(app, KeepADBTimer.Duration.MINUTES_15, "test");
        Button tile = only("timer");
        int writes = gateway.writes.size();
        clock.advance(15 * 60_000L + 1);
        tile.performClick();
        assertEquals("timer", startedDestination());
        assertNull(KeepADBTimer.status(app));
        assertEquals(writes, gateway.writes.size());
    }

    @Test
    public void withoutThePermissionTheTimerSaysSoAndStartsNothing() {
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        Button tile = only("timer");
        assertTrue(tile.isEnabled());
        assertTrue(tile.getText().toString(), tile.getText().toString().contains("Not available"));
        String reason = app.getString(R.string.home_shortcut_needs_permission);
        assertTrue(spoken(tile), spoken(tile).contains(reason));
        tile.performClick();
        assertEquals(reason, lastToast());
        assertNull(KeepADBTimer.status(app));
        assertEquals(List.of(), gateway.writes);

        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        section.refresh();
        assertEquals("Timer · 1 h", tile.getText().toString());
        assertFalse(spoken(tile), spoken(tile).contains(reason));
    }

    @Test
    public void anUnreadableStateExplainsItselfAndStartsNothing() {
        KeepADB.setGatewayForTesting(new KeepADBThrowingSettingsGateway());
        only("timer").performClick();
        assertEquals(app.getString(R.string.home_shortcut_unreadable), lastToast());
        assertNull(KeepADBTimer.status(app));
        only("copy_command").performClick();
        assertEquals(app.getString(R.string.home_shortcut_unreadable), lastToast());
    }

    @Test
    public void aRefusedSwitchOnIsReported() {
        gateway.setWriteSuccess(false);
        Button tile = only("timer");
        tile.performClick();
        assertEquals(app.getString(R.string.toggle_failed_toast), lastToast());
        assertNull(KeepADBTimer.status(app));
        assertEquals("Timer · 1 h", tile.getText().toString());
    }

    /** The timer switches Wifi-ADB on, so a covered tap must not reach it. */
    @Test
    public void aTapThroughAnotherWindowStartsNoTimer() {
        Button tile = only("timer");
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now, action, 1,
                    new MotionEvent.PointerProperties[]{new MotionEvent.PointerProperties()},
                    new MotionEvent.PointerCoords[]{new MotionEvent.PointerCoords()}, 0, 0, 1f, 1f, 0, 0,
                    0, MotionEvent.FLAG_WINDOW_IS_OBSCURED);
            tile.dispatchTouchEvent(event);
            event.recycle();
        }
        ShadowLooper.idleMainLooper();
        assertNull(KeepADBTimer.status(app));
        assertEquals(List.of(), gateway.writes);
    }

    // The other actions

    @Test
    public void protectionDiagnosticsAndWebhookOpenTheirPages() {
        only("protection").performClick();
        assertEquals(ProtectionActivity.class.getName(), shadowOf(activity).getNextStartedActivity()
                .getComponent().getClassName());
        only("diagnostics").performClick();
        assertEquals("diagnostics", startedDestination());
        only("webhook").performClick();
        assertEquals("webhook", startedDestination());
    }

    @Test
    public void pairAPcOpensTheHelp() {
        only("pair_pc").performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals(app.getString(R.string.connect_help_title),
                shadowOf(dialog).getTitle().toString());
    }

    @Test
    public void aDoubleTapOnPairAPcOpensOneDialog() {
        Button tile = only("pair_pc");
        int before = ShadowAlertDialog.getShownDialogs().size();
        tile.performClick();
        tile.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(before + 1, ShadowAlertDialog.getShownDialogs().size());
    }

    /** #1066: a "Show on this screen" ends on the return to the front; the open help follows. */
    @Test
    public void theOpenHelpIsMaskedAgainWhenTheScreenHidesAddresses() {
        KeepADBPreferences.setAppPrivacyEnabled(app, true);
        gateway = new KeepADBFakeSettingsGateway(true);
        KeepADB.setGatewayForTesting(gateway);
        seedEndpoint();
        Button tile = only("pair_pc");
        KeepADBPrivacy.setScreenMasked(activity, false);
        tile.performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(texts(dialog).contains("adb connect " + HOST + ":40123"));

        KeepADBPrivacy.concealAll(activity);
        section.refresh();

        assertTrue(texts(dialog).contains(KeepADBConnectHelp.COMMAND_CONNECT));
        assertTrue(texts(dialog).stream().noneMatch(text -> text.contains(HOST)));
    }

    @Test
    public void theOpenHelpClosesWithTheScreenAndComesBackAfterARotation() {
        only("pair_pc").performClick();
        ShadowLooper.idleMainLooper();
        AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
        Bundle state = new Bundle();
        section.save(state);
        section.destroy();
        assertFalse(first.isShowing());

        showSection();
        section.restore(state);
        ShadowLooper.idleMainLooper();
        AlertDialog second = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(second != first && second.isShowing());

        second.dismiss();
        ShadowLooper.idleMainLooper();
        Bundle closed = new Bundle();
        section.save(closed);
        section.restore(closed);
        ShadowLooper.idleMainLooper();
        assertSame("a closed help stays closed", second, ShadowAlertDialog.getLatestAlertDialog());
    }

    private static List<String> texts(AlertDialog dialog) {
        return all(dialog.getWindow().getDecorView(), TextView.class).stream()
                .map(view -> view.getText().toString()).collect(Collectors.toList());
    }

    private CharSequence clip() {
        ClipboardManager clipboard = app.getSystemService(ClipboardManager.class);
        return clipboard.getPrimaryClip() == null ? null
                : clipboard.getPrimaryClip().getItemAt(0).getText();
    }

    private void seedEndpoint() {
        KeepADBEndpointCoordinator.seedEndpointForTesting(HOST, 40123, System.currentTimeMillis());
    }

    @Test
    public void copyCommandCopiesTheKnownEndpoint() {
        gateway.setEnabledByUser(true);
        seedEndpoint();
        Button tile = only("copy_command");
        assertEquals("Copy command", tile.getText().toString());
        tile.performClick();
        assertEquals("adb connect " + HOST + ":40123", String.valueOf(clip()));
    }

    private void assertCopyExplains(int reasonRes) {
        Button tile = only("copy_command");
        tile.performClick();
        String reason = app.getString(reasonRes);
        assertEquals(reason, lastToast());
        for (String text : new String[]{spoken(tile), tile.getText().toString(), reason}) {
            assertFalse(text, text.contains("192.") || text.contains("40123"));
        }
        assertTrue(spoken(tile), spoken(tile).contains(reason));
        assertNull("nothing was copied", clip());
    }

    @Test
    public void copyCommandExplainsWhyItCannotCopyAndLeaksNothing() {
        seedEndpoint(); // a stale address must not win over "off"
        assertCopyExplains(R.string.home_shortcut_copy_off);
        gateway.setEnabledByUser(true);
        KeepADBPreferences.setAppPrivacyEnabled(app, true);
        assertCopyExplains(R.string.home_shortcut_copy_hidden);
        KeepADBPreferences.setAppPrivacyEnabled(app, false);
        KeepADBEndpointCoordinator.seedEndpointForTesting(null, 0, 0);
        assertCopyExplains(R.string.home_shortcut_copy_searching);
        seedEndpoint();
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        assertCopyExplains(R.string.home_shortcut_needs_permission);
    }

    /** "Hide on this screen" counts too, not only the stored switch. */
    @Test
    public void copyCommandRespectsTheEyeOfTheScreen() {
        gateway.setEnabledByUser(true);
        seedEndpoint();
        Button tile = only("copy_command");
        KeepADBPrivacy.setScreenMasked(activity, true);
        tile.performClick();
        assertEquals(app.getString(R.string.home_shortcut_copy_hidden), lastToast());
        assertNull(clip());
    }

    // The editor in the settings

    private SettingsActivity openEditor() {
        settings = Robolectric.buildActivity(SettingsActivity.class,
                SettingsActivity.entryIntent(app, "home.shortcuts")).setup();
        ShadowLooper.idleMainLooper();
        assertEquals("home", settings.get().currentTopic());
        return settings.get();
    }

    private static List<String> names(SettingsActivity screen) {
        List<String> names = new ArrayList<>();
        for (KeepADBSwitchRow row : all(screen.findViewById(R.id.settings_home_shortcuts),
                KeepADBSwitchRow.class)) {
            names.add((row.isChecked() ? "+" : "-") + row.getContentDescription());
        }
        return names;
    }

    private static View control(SettingsActivity screen, String tag) {
        View view = screen.findViewById(R.id.settings_home_shortcuts).findViewWithTag(tag);
        assertNotNull(tag, view);
        return view;
    }

    private static void tap(SettingsActivity screen, String tag) {
        View view = control(screen, tag);
        assertTrue(tag, view.isEnabled());
        view.performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void theEditorListsTheChosenOnesFirstAndBlocksAFourth() {
        SettingsActivity screen = openEditor();
        assertEquals(List.of("+1. Timer", "+2. Protection", "+3. Pair a PC", "-Diagnostics",
                "-Webhook", "-App instructions", "-Automation", "-Copy command"), names(screen));
        assertFalse(control(screen, "shortcut:webhook").isEnabled());
        TextView hint = screen.findViewById(R.id.settings_home_shortcuts_hint);
        assertEquals(app.getString(R.string.home_shortcuts_full), hint.getText().toString());

        tap(screen, "shortcut:protection");
        assertEquals(List.of("timer", "pair_pc"), selected());
        assertEquals(app.getString(R.string.home_shortcuts_hint), hint.getText().toString());
        tap(screen, "shortcut:webhook");
        assertEquals(List.of("timer", "pair_pc", "webhook"), selected());
        assertFalse(control(screen, "shortcut:protection").isEnabled());
    }

    @Test
    public void theEditorReordersAndKeepsTheFocusOnWhatMoved() {
        SettingsActivity screen = openEditor();
        assertFalse(control(screen, "shortcut:timer:up").isEnabled());
        assertFalse(control(screen, "shortcut:pair_pc:down").isEnabled());
        assertEquals("Move Pair a PC up", spoken(control(screen, "shortcut:pair_pc:up")));
        assertEquals("Move Timer down", spoken(control(screen, "shortcut:timer:down")));
        tap(screen, "shortcut:pair_pc:up");
        assertEquals(List.of("timer", "pair_pc", "protection"), selected());
        assertTrue(control(screen, "shortcut:pair_pc:up").isFocused());
        tap(screen, "shortcut:pair_pc:up");
        assertEquals(List.of("pair_pc", "timer", "protection"), selected());
        assertTrue("up ended, down still works", control(screen, "shortcut:pair_pc:down").isFocused());
        tap(screen, "shortcut:timer:down");
        assertEquals(List.of("pair_pc", "protection", "timer"), selected());
        assertEquals("+1. Pair a PC", names(screen).get(0));
    }

    @Test
    public void theEditorCanRemoveEverythingAndRestoreTheDefault() {
        SettingsActivity screen = openEditor();
        for (String id : DEFAULTS) tap(screen, "shortcut:" + id);
        assertEquals(List.of(), selected());
        assertTrue(names(screen).stream().allMatch(name -> name.startsWith("-")));
        screen.findViewById(R.id.settings_home_shortcuts_restore).performClick();
        assertEquals(DEFAULTS, selected());
        assertEquals("+1. Timer", names(screen).get(0));
    }

    @Test
    public void everyEditorControlIsLargeEnough() {
        SettingsActivity screen = openEditor();
        ViewGroup list = screen.findViewById(R.id.settings_home_shortcuts);
        List<View> controls = new ArrayList<>(all(list, View.class));
        controls.removeIf(view -> !view.hasOnClickListeners());
        controls.add(screen.findViewById(R.id.settings_home_shortcuts_restore));
        assertEquals("eight switches, three pairs of arrows and restore", 15, controls.size());
        for (View view : controls) {
            assertTrue(view.getTag() + " " + view.getHeight(), view.getHeight() >= 48);
            assertTrue(view.getTag() + " " + view.getWidth(), view.getWidth() >= 48);
        }
    }

    /** D-2: the title keeps the width of the page instead of breaking inside a word. */
    @Test
    @Config(fontScale = 2f)
    public void largeTextPutsTheArrowsBelowTheTitle() {
        SettingsActivity screen = openEditor();
        View row = control(screen, "shortcut:protection");
        View up = control(screen, "shortcut:protection:up");
        assertEquals("full width", control(screen, "shortcut:webhook").getWidth(), row.getWidth());
        int[] rowAt = new int[2];
        int[] upAt = new int[2];
        row.getLocationOnScreen(rowAt);
        up.getLocationOnScreen(upAt);
        assertTrue("below", upAt[1] >= rowAt[1] + row.getHeight());
        assertTrue(up.getWidth() >= 48 && up.getHeight() >= 48);
    }

    /** The catalog focuses this container, so it needs a name for the screen reader. */
    @Test
    public void theSearchTargetHasASpokenName() {
        View target = openEditor().findViewById(R.id.settings_home_shortcuts);
        assertEquals(app.getString(R.string.home_shortcuts_title),
                String.valueOf(target.getContentDescription()));
    }

    @Test
    @Config(qualifiers = "television")
    public void aTvDoesNotStoreAShortcutItDoesNotOffer() {
        store("");
        assertFalse(HomeShortcuts.add(app, HomeShortcut.COPY_COMMAND));
        assertEquals("", prefs().getString("home_shortcuts", null));
    }

    @Test
    public void theOverviewNamesTheChosenShortcuts() {
        assertEquals("Timer · Protection · Pair a PC", KeepADBSettingsValues.homeValue(app));
        store("");
        assertNotEquals("", KeepADBSettingsValues.homeValue(app));
        assertEquals(app.getString(R.string.home_shortcuts_none), KeepADBSettingsValues.homeValue(app));
    }

    @Test
    public void theSearchFindsTheEditorUnderHome() {
        for (String query : new String[]{"shortcuts", "add action", "reorder", "pair a pc"}) {
            assertTrue(query, KeepADBSettingsCatalog.CATALOG.search(app, query).stream()
                    .anyMatch(entry -> entry.id.equals("home.shortcuts")));
        }
        assertEquals("home", KeepADBSettingsCatalog.CATALOG.topicOf(
                KeepADBSettingsCatalog.CATALOG.entry("home.shortcuts")).id);
    }
}
