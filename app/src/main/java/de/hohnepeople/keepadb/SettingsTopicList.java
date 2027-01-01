package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Map;
import java.util.function.BiConsumer;
import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** Builds the same topic rows wherever the settings list is shown. */
final class SettingsTopicList {
    private SettingsTopicList() {}

    static void build(Activity activity, LinearLayout groups,
            Map<Catalog.Topic, KeepADBValueRow> rows, BiConsumer<Catalog.Topic, View> open) {
        for (Catalog.Group group : KeepADBSettingsCatalog.forScreen(activity).groups) {
            TextView heading = KeepADBUiKit.text(activity, activity.getString(group.titleRes), 14, R.color.ui_mut);
            heading.setAccessibilityHeading(true);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = KeepADBUiKit.dp(activity, 16);
            params.bottomMargin = KeepADBUiKit.dp(activity, 8);
            groups.addView(heading, params);
            LinearLayout panel = KeepADBUiKit.panel(activity, R.drawable.bg_panel);
            int inset = KeepADBUiKit.dp(activity, 2);
            panel.setPadding(inset, inset, inset, inset);
            groups.addView(panel);
            for (Catalog.Topic topic : group.topics) {
                KeepADBValueRow row = new KeepADBValueRow(activity, activity.getString(topic.titleRes),
                        v -> open.accept(topic, v));
                row.setTag("topic:" + topic.id);
                panel.addView(row);
                rows.put(topic, row);
            }
        }
    }

    static void refresh(Activity activity, Map<Catalog.Topic, KeepADBValueRow> rows) {
        rows.forEach((topic, row) -> row.setValue(KeepADBSettingsCatalog.value(activity, topic)));
    }

    static String accessibilityTarget(View list) {
        View target = SettingsNavigation.screenReaderFocus(list);
        if (target == null) return null;
        if (target.getId() == R.id.settings_search_field) return "field";
        return target.getTag() instanceof String ? (String) target.getTag() : null;
    }

    static void restoreAccessibility(View list, String tag) {
        if (tag == null) return;
        View target = "field".equals(tag) ? list.findViewById(R.id.settings_search_field)
                : list.findViewWithTag(tag);
        if (target == null) return;
        // A newly attached window clears earlier accessibility focus when it becomes active.
        if (target.hasWindowFocus()) {
            focusForScreenReader(target);
            return;
        }
        target.getViewTreeObserver().addOnWindowFocusChangeListener(
                new ViewTreeObserver.OnWindowFocusChangeListener() {
                    @Override public void onWindowFocusChanged(boolean active) {
                        if (!active) return;
                        target.getViewTreeObserver().removeOnWindowFocusChangeListener(this);
                        target.post(() -> focusForScreenReader(target));
                    }
                });
    }

    private static void focusForScreenReader(View target) {
        if (target.isShown()) target.performAccessibilityAction(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
    }
}
