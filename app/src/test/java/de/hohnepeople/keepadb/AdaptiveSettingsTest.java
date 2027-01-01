package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.os.Bundle;
import android.widget.EditText;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1000dp-h800dp")
public class AdaptiveSettingsTest {
    @Test public void wideSettingsKeepTopicsVisibleNextToDetail() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        activity.openTopic("appearance");
        assertEquals(View.VISIBLE, activity.findViewById(R.id.settings_overview).getVisibility());
        View overview = activity.findViewById(R.id.settings_overview);
        View pages = activity.findViewById(R.id.settings_pages);
        assertTrue(overview.getParent() instanceof android.widget.ScrollView);
        assertTrue(pages.getParent() instanceof android.widget.ScrollView);
        assertTrue(overview.getParent() != pages.getParent());
        assertEquals(android.widget.LinearLayout.HORIZONTAL,
                ((android.widget.LinearLayout) overview.getParent().getParent()).getOrientation());
    }

    @Test public void searchCursorSurvivesCompactDetail() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        controller.get().openTopic("appearance");
        ShadowLooper.idleMainLooper();
        EditText field = controller.get().findViewById(R.id.settings_search_field);
        field.setText("timer");
        field.requestFocus();
        field.setSelection(1, 3);
        for (String size : new String[]{"w360dp-h800dp", "w1000dp-h800dp"}) {
            Bundle state = new Bundle();
            controller.pause().saveInstanceState(state).stop().destroy();
            assertTrue("missing selection before " + size, state.containsKey("settings_search_selection"));
            RuntimeEnvironment.setQualifiers(size);
            controller = Robolectric.buildActivity(SettingsActivity.class).setup(state);
            ShadowLooper.idleMainLooper();
            assertEquals("appearance", controller.get().currentTopic());
            if (size.startsWith("w360")) {
                // A hidden editor cannot retain window focus on a compact device.
                controller.get().findViewById(R.id.settings_search_field).clearFocus();
            }
        }
        field = controller.get().findViewById(R.id.settings_search_field);
        assertTrue("Actual focus " + field.getRootView().findFocus(), field.isFocused());
        assertEquals("timer", field.getText().toString());
        assertEquals(1, field.getSelectionStart());
        assertEquals(3, field.getSelectionEnd());
    }
    @Test public void resizeToCompactKeepsPageDraftAndFocus() {
        ActivityController<SettingsActivity> first = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = first.get();
        activity.openTopic("webhook");
        EditText url = activity.findViewById(R.id.settings_webhook_url);
        url.setText("https://draft.example/path");
        url.requestFocus();
        ShadowLooper.idleMainLooper();
        Bundle saved = new Bundle();
        first.pause().saveInstanceState(saved).stop().destroy();
        RuntimeEnvironment.setQualifiers("w360dp-h800dp");
        SettingsActivity restored = Robolectric.buildActivity(SettingsActivity.class).setup(saved).get();
        ShadowLooper.idleMainLooper();
        EditText field = restored.findViewById(R.id.settings_webhook_url);
        assertEquals("webhook", restored.currentTopic());
        assertEquals("https://draft.example/path", field.getText().toString());
        assertTrue("Actual focus " + field.getRootView().findFocus(), field.isFocused());
        assertEquals(View.GONE, restored.findViewById(R.id.settings_overview).getVisibility());
    }

    @Test public void backRestoresRowUsedBesideAnOpenDetail() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        activity.openTopic("appearance");
        ShadowLooper.idleMainLooper();
        View row = activity.topicRow("timer");
        row.performClick();
        ShadowLooper.idleMainLooper();
        activity.onBackPressed();
        ShadowLooper.idleMainLooper();
        assertEquals("appearance", activity.currentTopic());
        assertTrue(row.isFocused());
    }

    @Test public void wideListKeepsTopicFocus() { roundTrip("topic:timer"); }

    @Test public void wideListKeepsSearchResultFocus() { roundTrip("search:timer.default_duration"); }

    @Test public void wideListKeepsIndependentScroll() { roundTrip(null); }

    private void roundTrip(String tag) {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        controller.get().openTopic("diagnostics");
        ShadowLooper.idleMainLooper();
        View overview = controller.get().findViewById(R.id.settings_overview);
        if (tag != null) {
            if (tag.startsWith("search:")) {
                ((EditText) overview.findViewById(R.id.settings_search_field)).setText("timer");
            }
            assertTrue(overview.findViewWithTag(tag).requestFocusFromTouch());
        } else {
            ((View) overview.getParent()).scrollTo(0, 100);
            assertEquals(100, ((View) overview.getParent()).getScrollY());
        }
        for (String size : new String[]{"w360dp-h800dp", "w1000dp-h800dp"}) {
            Bundle state = new Bundle();
            controller.pause().saveInstanceState(state).stop().destroy();
            RuntimeEnvironment.setQualifiers(size);
            controller = Robolectric.buildActivity(SettingsActivity.class).setup(state);
            ShadowLooper.idleMainLooper();
            overview = controller.get().findViewById(R.id.settings_overview);
            if (size.startsWith("w360")) {
                if (overview.findFocus() != null) overview.findFocus().clearFocus();
                controller.get().scroller().scrollTo(0, 0);
            }
        }
        if (tag != null) assertTrue(overview.findViewWithTag(tag).isFocused());
        else assertEquals(100, ((View) overview.getParent()).getScrollY());
    }

    @Test public void liveResizeAcrossScaledBreakpointRecreatesWindow() {
        RuntimeEnvironment.setQualifiers("w890dp-h800dp");
        RuntimeEnvironment.setFontScale(1.5f);
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        View root = activity.getWindow().getDecorView();
        RuntimeEnvironment.setQualifiers("w910dp-h800dp");
        root.layout(0, 0, root.getWidth() + 20, root.getHeight());
        ShadowLooper.idleMainLooper();
        assertTrue(activity.isDestroyed());
    }

    @Test public void accessibilityFocusReturnsToListBesideDetail() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        activity.openTopic("appearance");
        ShadowLooper.idleMainLooper();
        org.robolectric.shadows.ShadowAccessibilityManager manager = org.robolectric.Shadows.shadowOf(
                activity.getSystemService(android.view.accessibility.AccessibilityManager.class));
        manager.setEnabled(true);
        manager.setTouchExplorationEnabled(true);
        View row = activity.topicRow("timer");
        row.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        assertTrue("initial accessibility focus", row.isAccessibilityFocused());
        controller.recreate();
        ShadowLooper.idleMainLooper();
        assertTrue("restored accessibility focus", controller.get().topicRow("timer").isAccessibilityFocused());
    }
}
