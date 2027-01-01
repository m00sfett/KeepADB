package de.hohnepeople.keepadb.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityRecord;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import de.hohnepeople.keepadb.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAccessibilityManager;
import org.robolectric.util.ReflectionHelpers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** #1464: role, state and behavior of the shared components (section 3 of the UI specification). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real text widths
public class KeepADBComponentsTest {
    private ActivityController<Activity> controller;
    private Activity activity;
    private LinearLayout page;

    @Before
    public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        activity.setTheme(R.style.Theme_KeepADB);
        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        activity.setContentView(page);
    }

    private <T extends View> T show(T view) {
        page.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        shadowOf(Looper.getMainLooper()).idle();
        return view;
    }

    private int dp(int value) {
        return KeepADBUiKit.dp(activity, value);
    }

    // --- Value row -------------------------------------------------------------------------------

    @Test
    public void aValueRowIsOneButtonThatReadsTitleThenValue() {
        int[] opened = {0};
        KeepADBValueRow row = show(new KeepADBValueRow(activity, "Timer", v -> opened[0]++));
        row.setValue("1 hour");

        AccessibilityNodeInfo node = row.createAccessibilityNodeInfo();
        assertEquals(Button.class.getName(), node.getClassName().toString());
        assertEquals("Timer, 1 hour", node.getContentDescription().toString());
        assertTrue(row.isFocusable());
        for (int i = 0; i < row.getChildCount(); i++) {
            assertFalse("no second stop", row.getChildAt(i).isImportantForAccessibility());
        }
        row.performClick();
        assertEquals(1, opened[0]);

        row.setValue("");
        assertEquals("Timer", row.getContentDescription().toString());
    }

    @Test
    public void aLongValueMovesBelowTheTitle() {
        KeepADBValueRow row = show(new KeepADBValueRow(activity, "Network protection", v -> { }));
        row.setValue("Balanced");
        relayout();
        assertFalse(row.isStacked());
        assertTrue(row.getHeight() >= dp(48));
        assertTrue("value at the end", row.getChildAt(1).getLeft() > row.getChildAt(0).getRight());

        row.setValue("Only on the four Wi-Fi networks you trust, checked by their access point");
        relayout();
        assertTrue(row.isStacked());
        assertTrue(row.getChildAt(1).getTop() >= row.getChildAt(0).getBottom());
        assertTrue("nothing is cut", row.getHeight() >= row.getChildAt(1).getBottom());
    }

    @Test
    public void aValueRowMirrorsForRightToLeft() {
        KeepADBValueRow row = show(new KeepADBValueRow(activity, "Timer", v -> { }));
        row.setValue("1 hour");
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        relayout();
        assertTrue(row.getChildAt(0).getLeft() > row.getChildAt(1).getRight());
    }

    private void relayout() {
        page.requestLayout();
        page.measure(View.MeasureSpec.makeMeasureSpec(dp(360), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dp(800), View.MeasureSpec.AT_MOST));
        page.layout(0, 0, page.getMeasuredWidth(), page.getMeasuredHeight());
    }

    // --- Switch row and info control -------------------------------------------------------------

    @Test
    public void aSwitchRowIsOneSwitchAndReportsOnlyTheUser() {
        List<Boolean> heard = new ArrayList<>();
        KeepADBSwitchRow row = show(new KeepADBSwitchRow(activity, "Keep display on",
                (r, checked) -> heard.add(checked)));
        row.setChecked(true);
        assertTrue("setting the stored value is no change by the user", heard.isEmpty());

        AccessibilityNodeInfo node = row.createAccessibilityNodeInfo();
        assertEquals(Switch.class.getName(), node.getClassName().toString());
        assertEquals("Keep display on", node.getContentDescription().toString());
        assertTrue(node.isCheckable());
        assertTrue(node.isChecked());

        row.performClick();
        assertEquals(List.of(false), heard);
        assertFalse(row.createAccessibilityNodeInfo().isChecked());

        row.requestFocus();
        assertEquals("focus alone changes nothing", 1, heard.size());
    }

    @Test
    public void theInfoControlIsItsOwnStopAndOnlyOneIsOpen() {
        KeepADBInfoControl.Page help = new KeepADBInfoControl.Page();
        TextView first = new TextView(activity);
        TextView second = new TextView(activity);
        KeepADBInfoControl a = new KeepADBInfoControl(activity, "Webhook", first, help);
        KeepADBInfoControl b = new KeepADBInfoControl(activity, "Timer", second, help);
        int[] switched = {0};
        KeepADBSwitchRow row = show(new KeepADBSwitchRow(activity, "Webhook", (r, c) -> switched[0]++));
        row.setInfo(a);

        AccessibilityNodeInfo node = a.createAccessibilityNodeInfo();
        assertEquals(ImageButton.class.getName(), node.getClassName().toString());
        assertEquals("Details about Webhook", node.getContentDescription().toString());
        assertEquals("Collapsed", node.getStateDescription().toString());
        assertTrue(a.isFocusable());
        assertEquals(View.GONE, first.getVisibility());

        a.performClick();
        assertEquals("Expanded", a.getStateDescription().toString());
        assertEquals(View.VISIBLE, first.getVisibility());
        assertEquals("help never changes the setting", 0, switched[0]);

        b.performClick();
        assertEquals(View.GONE, first.getVisibility());
        assertEquals("Collapsed", a.getStateDescription().toString());
        assertEquals(View.VISIBLE, second.getVisibility());

        b.performClick();
        assertEquals(View.GONE, second.getVisibility());
        a.performClick();
        assertEquals("opens again after the other closed itself", View.VISIBLE, first.getVisibility());
    }

    /** T-4: the state must be visible without color. */
    @Test
    public void theThumbIsLargerWhenOn() {
        for (int enabled : new int[]{android.R.attr.state_enabled, -android.R.attr.state_enabled}) {
            assertEquals(dp(24), thumbSize(enabled, android.R.attr.state_checked));
            assertEquals(dp(16), thumbSize(enabled, -android.R.attr.state_checked));
        }
    }

    private static void draw(View view) {
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
                view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888)));
    }

    private int thumbSize(int... state) {
        Drawable thumb = activity.getDrawable(R.drawable.ui_switch_thumb);
        thumb.setState(state);
        thumb.setBounds(0, 0, dp(32), dp(32));
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(dp(32), dp(32),
                android.graphics.Bitmap.Config.ARGB_8888);
        thumb.draw(new android.graphics.Canvas(bitmap));
        int size = 0;
        for (int x = 0; x < bitmap.getWidth(); x++) {
            if (android.graphics.Color.alpha(bitmap.getPixel(x, bitmap.getHeight() / 2)) > 127) size++;
        }
        return size;
    }

    @Test
    public void everySwitchOfTheAppUsesTheSharedLook() {
        Drawable.ConstantState shared = activity.getDrawable(R.drawable.ui_switch_thumb).getConstantState();
        assertEquals(shared.getClass(), new Switch(activity).getThumbDrawable().getConstantState().getClass());
        assertTrue(new Switch(activity).getSwitchMinWidth() >= dp(52));
        Switch toggle = show(new Switch(activity));
        for (boolean checked : new boolean[]{false, true}) {
            toggle.setChecked(checked);
            toggle.jumpDrawablesToCurrentState();
            relayout();
            draw(toggle);
            assertEquals("the track keeps its height, checked: " + checked,
                    dp(32), toggle.getTrackDrawable().getBounds().height());
            assertEquals(dp(32), toggle.getThumbDrawable().getBounds().width());
        }
        assertEquals(null, new Switch(activity).getThumbTintList());
    }

    // --- Choice and tabs -------------------------------------------------------------------------

    @Test
    public void aChoiceIsARadioGroupWithOneSelection() {
        KeepADBChoiceGroup group = show(new KeepADBChoiceGroup(activity));
        group.addChoice(R.id.theme_light, "Light");
        group.addChoice(R.id.theme_dark, "Dark");
        List<Integer> heard = new ArrayList<>();
        group.bind(R.id.theme_dark, heard::add);
        assertTrue(heard.isEmpty());

        assertEquals(RadioGroup.class.getName(), group.getAccessibilityClassName().toString());
        RadioButton light = group.findViewById(R.id.theme_light);
        RadioButton dark = group.findViewById(R.id.theme_dark);
        AccessibilityNodeInfo node = dark.createAccessibilityNodeInfo();
        assertEquals(RadioButton.class.getName(), node.getClassName().toString());
        assertTrue(node.isChecked());

        light.requestFocus();
        assertTrue("focus alone chooses nothing", dark.isChecked());
        light.performClick();
        light.performClick();
        assertEquals(List.of(R.id.theme_light), heard);
        assertFalse(dark.isChecked());
        assertTrue(light.getMinHeight() >= dp(48));
    }

    @Test
    public void tabsAnnounceTheirRoleAndTheSelectedOne() {
        List<Integer> heard = new ArrayList<>();
        KeepADBTabs tabs = show(new KeepADBTabs(activity,
                new CharSequence[]{"Trusted", "Unknown", "Blocked"}, 0, heard::add));
        List<View> all = new ArrayList<>();
        LinearLayout row = (LinearLayout) tabs.getChildAt(0);
        for (int i = 0; i < row.getChildCount(); i++) all.add(row.getChildAt(i));

        AccessibilityNodeInfo node = all.get(0).createAccessibilityNodeInfo();
        assertEquals("Tab", String.valueOf(node.getExtras().getCharSequence(KeepADBTabs.ROLE_KEY)));
        assertTrue(node.isSelected());
        assertTrue("bold, not only colored", ((TextView) all.get(0)).getTypeface().isBold());

        all.get(1).requestFocus();
        assertEquals("focus alone selects nothing", 0, tabs.getSelected());
        all.get(2).performClick();
        all.get(2).performClick();
        assertEquals(List.of(2), heard);
        assertFalse(all.get(0).createAccessibilityNodeInfo().isSelected());
        assertFalse(((TextView) all.get(0)).getTypeface().isBold());
        assertTrue(all.get(2).createAccessibilityNodeInfo().isSelected());
        assertTrue(((TextView) all.get(0)).getMinHeight() >= dp(48));
    }

    @Test
    public void aTabWithAShortLabelIsStillWideEnoughToTap() {
        KeepADBTabs tabs = show(new KeepADBTabs(activity, new CharSequence[]{"I", "II"}, 0, i -> {}));
        View tab = ((LinearLayout) tabs.getChildAt(0)).getChildAt(0);
        tabs.measure(View.MeasureSpec.makeMeasureSpec(dp(360), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        assertTrue("width " + tab.getMeasuredWidth(), tab.getMeasuredWidth() >= dp(48));
        assertTrue("height " + tab.getMeasuredHeight(), tab.getMeasuredHeight() >= dp(48));
    }

    // --- Warning, confirmation, tile, empty state -------------------------------------------------

    /** Updates sent by a live region, whatever they carry; TalkBack reads each one. */
    private long announcements() {
        // Android holds content updates back for 100 ms to merge them.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        return accessibility().getSentAccessibilityEvents().stream()
                .filter(e -> e.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                .filter(e -> {
                    View source = shadowOf((AccessibilityRecord) e).getSourceRoot();
                    return source != null && source.getAccessibilityLiveRegion()
                            != View.ACCESSIBILITY_LIVE_REGION_NONE;
                })
                .count();
    }

    private final Set<String> spoken = new HashSet<>();

    /** Offers these episodes the way Home does: whatever the row asks for counts as spoken. */
    private void announce(KeepADBWarningRow row, String... episodes) {
        row.announceOnce(() -> spoken.addAll(List.of(episodes)) ? "Force mode is on" : null);
    }

    private ShadowAccessibilityManager accessibility() {
        return shadowOf(activity.getSystemService(AccessibilityManager.class));
    }

    /** Binds the reader without any of Android's callbacks. */
    private void bindScreenReader() {
        AccessibilityServiceInfo reader = new AccessibilityServiceInfo();
        reader.feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN;
        accessibility().setEnabledAccessibilityServiceList(List.of(reader));
    }

    private void screenReader() {
        bindScreenReader();
        accessibility().setEnabled(true);
    }

    /** What Android calls when a service was bound, unbound or changed (public from API 33 on). */
    private void servicesChanged() {
        Object client = ReflectionHelpers.getField(
                activity.getSystemService(AccessibilityManager.class), "mClient");
        ReflectionHelpers.callInstanceMethod(client, "notifyServicesStateChanged",
                ReflectionHelpers.ClassParameter.from(long.class, 0L));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private int registeredListeners() {
        AccessibilityManager manager = activity.getSystemService(AccessibilityManager.class);
        Map<?, ?> state = ReflectionHelpers.getField(accessibility(), "onAccessibilityStateChangeListeners");
        Map<?, ?> touch = ReflectionHelpers.getField(manager, "mTouchExplorationStateChangeListeners");
        Map<?, ?> services = ReflectionHelpers.getField(manager, "mServicesStateChangeListeners");
        return state.size() + touch.size() + (services == null ? 0 : services.size());
    }

    private void windowFocus(boolean focused) {
        controller.windowFocusChanged(focused);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private KeepADBWarningRow warning() {
        KeepADBWarningRow row = new KeepADBWarningRow(activity);
        for (int i = 0; i < 4; i++) row.addView(new TextView(activity));
        row.setTitle("Force mode is on", "Force mode is on");
        return show(row);
    }

    @Test
    public void anInfoControlFromALayoutIsClosedUntilItIsBound() {
        assertFalse(new KeepADBInfoControl(activity, (android.util.AttributeSet) null).isExpanded());
    }

    @Test
    public void aNewWarningIsAnnouncedOncePerEpisode() {
        screenReader();
        windowFocus(true);
        KeepADBWarningRow row = warning();
        announce(row, "episode-1");
        assertEquals(1, announcements());

        announce(row, "episode-1");
        announce(warning(), "episode-1"); // the screen was recreated
        assertEquals("redrawing or returning stays silent", 1, announcements());

        announce(row, "episode-1", "episode-2");
        assertEquals("a further cause is news", 2, announcements());
        announce(row, "episode-2");
        assertEquals("one cause ended", 2, announcements());

        row.setVisibility(View.GONE);
        announce(row, "episode-3");
        assertEquals("nothing on screen, nothing spoken", 2, announcements());
        row.setVisibility(View.VISIBLE);
        announce(row, "episode-3");
        assertEquals("spoken once it shows", 3, announcements());

        View region = row.getChildAt(0);
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, region.getAccessibilityLiveRegion());
        assertTrue("TalkBack can reach the region", region.isImportantForAccessibility());
        assertEquals("the row itself would repeat every change inside it",
                View.ACCESSIBILITY_LIVE_REGION_NONE, row.getAccessibilityLiveRegion());
    }

    @Test
    public void aWarningCountsAsAnnouncedOnlyWhenAScreenReaderCanReadIt() {
        windowFocus(true);
        KeepADBWarningRow row = warning();
        announce(row, "late-1");
        assertEquals("accessibility is off", 0, announcements());

        // Another service, such as a password manager, reads nothing aloud.
        shadowOf(activity.getSystemService(AccessibilityManager.class)).setEnabled(true);
        announce(row, "late-1");
        assertEquals("no screen reader", 0, announcements());

        windowFocus(false);
        screenReader();
        announce(row, "late-1");
        assertEquals("redrawn behind another window", 0, announcements());
        windowFocus(true);
        assertEquals("spoken on return", 1, announcements());

        announce(row, "late-1");
        windowFocus(false);
        windowFocus(true);
        assertEquals("redrawing and returning stay silent", 1, announcements());
    }

    /** The volume key shortcut turns TalkBack on over a Home that is neither redrawn nor left. */
    @Test
    public void aReaderTurnedOnOverTheFocusedScreenSpeaksTheWaitingWarning() {
        windowFocus(true);
        accessibility().setEnabled(true); // a password manager, so accessibility itself stays on
        announce(warning(), "shortcut-34");
        servicesChanged();
        assertEquals("nobody reads aloud yet", 0, announcements());

        bindScreenReader();
        servicesChanged();
        assertEquals(1, announcements());
        servicesChanged();
        accessibility().setTouchExplorationEnabled(true);
        assertEquals("every further callback stays silent", 1, announcements());
    }

    /** Below API 33 Android reports no service changes, but it does report Explore by touch. */
    @Test
    @Config(sdk = 30)
    public void aReaderTurnedOnOverTheFocusedScreenSpeaksOnAndroid11() {
        windowFocus(true);
        accessibility().setEnabled(true); // a password manager, so accessibility itself stays on
        announce(warning(), "shortcut-30");
        assertEquals("nobody reads aloud yet", 0, announcements());

        bindScreenReader();
        accessibility().setTouchExplorationEnabled(true);
        assertEquals(1, announcements());
        accessibility().setTouchExplorationEnabled(false);
        accessibility().setTouchExplorationEnabled(true);
        assertEquals("off and on again stays silent", 1, announcements());
    }

    @Test
    public void aReaderThatTurnsAccessibilityItselfOnSpeaksTheWaitingWarning() {
        windowFocus(true);
        announce(warning(), "first-service");
        assertEquals(0, announcements());

        screenReader();
        assertEquals(1, announcements());
    }

    @Test
    public void aReaderTurnedOnBehindAnotherWindowWaitsForTheFocus() {
        windowFocus(false);
        accessibility().setEnabled(true);
        announce(warning(), "behind");

        bindScreenReader();
        servicesChanged();
        assertEquals(0, announcements());
        windowFocus(true);
        assertEquals(1, announcements());
    }

    @Test
    public void aRowObservesReadersOnlyWhileAttached() {
        int before = registeredListeners();
        KeepADBWarningRow row = warning();
        assertEquals("state, Explore by touch and services", before + 3, registeredListeners());
        page.removeView(row);
        assertEquals(before, registeredListeners());
        page.addView(row);
        assertEquals(before + 3, registeredListeners());
        page.removeView(row);
        assertEquals(before, registeredListeners());
    }

    @Test
    @Config(sdk = 30)
    public void aRowObservesReadersOnlyWhileAttachedOnAndroid11() {
        int before = registeredListeners();
        KeepADBWarningRow row = warning();
        assertEquals("state and Explore by touch", before + 2, registeredListeners());
        page.removeView(row);
        assertEquals(before, registeredListeners());
    }

    @Test
    public void theRowAsksForTheNewsOnlyWhenItCanBeHeardAndSpeaksItAsGiven() {
        windowFocus(true);
        int[] asked = {0};
        KeepADBWarningRow row = warning();
        row.announceOnce(() -> asked[0]++ == 0 ? "Force mode is on, until 14:30" : null);
        assertEquals(0, announcements());
        accessibility().setEnabled(true);
        servicesChanged();
        windowFocus(false);
        bindScreenReader();
        servicesChanged();
        assertEquals("asking counts as speaking", 0, asked[0]);

        windowFocus(true);
        assertEquals(1, announcements());
        assertEquals("Force mode is on, until 14:30",
                String.valueOf(row.getChildAt(0).getContentDescription()));
        servicesChanged();
        assertEquals("nothing new", 1, announcements());
    }

    @Test
    public void aConfirmationStartsOnCancel() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false); // keyboard or remote
        int[] applied = {0};
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Turn off protection?").setMessage("KeepADB may start in any network.")
                .setPositiveButton("Turn off", (d, w) -> applied[0]++)
                .setNegativeButton(android.R.string.cancel, null).create();
        KeepADBConfirmation.show(dialog);
        shadowOf(Looper.getMainLooper()).idle();

        Button apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        assertTrue(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocused());
        assertTrue("also when a touch user reaches for the keyboard later",
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocusedByDefault());
        assertFalse(apply.isFocused());
        assertEquals(dialog.getContext().getColor(R.color.ui_warn), apply.getCurrentTextColor());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("cancel changes nothing", 0, applied[0]);
    }

    @Test
    public void aShortcutTileSpeaksItsFullActionName() {
        Button tile = show(KeepADBUiKit.shortcutTile(activity, R.drawable.ic_timer, "1 h",
                "Turn on Wifi-ADB for 1 hour", v -> { }));
        AccessibilityNodeInfo node = tile.createAccessibilityNodeInfo();
        assertEquals(Button.class.getName(), node.getClassName().toString());
        assertEquals("Turn on Wifi-ADB for 1 hour", node.getContentDescription().toString());
        assertEquals("1 h", tile.getText().toString());
        assertTrue("icon above the label", tile.getCompoundDrawables()[1] != null);
        assertTrue("the label may wrap", tile.getMaxLines() > 1);
    }

    @Test
    public void anEmptyStateOffersTheNextAction() {
        int[] clicked = {0};
        LinearLayout empty = show(KeepADBUiKit.emptyState(activity, "No networks yet.", "Add network",
                v -> clicked[0]++));
        assertEquals("No networks yet.", ((TextView) empty.getChildAt(0)).getText().toString());
        Button action = (Button) empty.getChildAt(1);
        action.performClick();
        assertEquals(1, clicked[0]);
        assertTrue(action.getMinHeight() >= dp(48));
        assertEquals(activity.getColor(R.color.ui_on), action.getCurrentTextColor());
    }

    // --- Package ---------------------------------------------------------------------------------

    /** The package must stay usable by screens and by a later app without this app's classes. */
    @Test
    public void theUiPackageUsesNothingOfTheRootPackageButResources() throws IOException {
        Path root = Paths.get("src/main/java/de/hohnepeople/keepadb/ui");
        if (!Files.exists(root)) root = Paths.get("app").resolve(root);
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> sources = files.filter(f -> f.toString().endsWith(".java"))
                    .collect(Collectors.toList());
            assertTrue(sources.size() >= 9);
            for (Path file : sources) {
                String rest = new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8)
                        .replaceFirst("package de\\.hohnepeople\\.keepadb\\.ui;", "")
                        .replace("import de.hohnepeople.keepadb.R;", "")
                        .replaceAll("de\\.hohnepeople\\.keepadb\\.ui\\.", "");
                assertFalse(file.toString(), rest.contains("de.hohnepeople.keepadb"));
            }
        }
    }
}
