package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import de.hohnepeople.keepadb.ui.KeepADBSwitchRow;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1465: chooses and orders the Home shortcuts on the Home screen page of the settings: the chosen
 * ones first, in their order and with arrows to move them, then the others. Every control carries
 * a tag, so the settings find it again after Back or a rotation.
 */
final class HomeShortcutsEditor {
    private final Activity activity;
    private final LinearLayout list;
    private final TextView hint;
    /** What {@link #list} shows; null before the first draw. */
    private List<HomeShortcut> shown;
    private List<HomeShortcut> shownOffered;

    HomeShortcutsEditor(Activity activity) {
        this.activity = activity;
        list = activity.findViewById(R.id.settings_home_shortcuts);
        hint = activity.findViewById(R.id.settings_home_shortcuts_hint);
        activity.findViewById(R.id.settings_home_shortcuts_restore).setOnClickListener(v -> {
            KeepADBPreferences.restoreDefaultHomeShortcuts(activity);
            refresh();
        });
    }

    void refresh() {
        List<HomeShortcut> selected = HomeShortcuts.selected(activity);
        List<HomeShortcut> offered = HomeShortcuts.offered(activity);
        if (selected.equals(shown) && offered.equals(shownOffered)) return;
        shown = selected;
        shownOffered = offered;
        boolean full = selected.size() >= HomeShortcuts.MAX;
        hint.setText(full ? R.string.home_shortcuts_full : R.string.home_shortcuts_hint);
        list.removeAllViews();
        for (int i = 0; i < selected.size(); i++) addChosen(selected.get(i), i, selected.size());
        List<HomeShortcut> others = new ArrayList<>(offered);
        others.removeAll(selected);
        for (HomeShortcut shortcut : others) {
            KeepADBSwitchRow row = addSwitch(list, shortcut, activity.getString(shortcut.titleRes));
            row.setEnabled(!full);
        }
    }

    private void addChosen(HomeShortcut shortcut, int index, int count) {
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        // D-2: at large text the title needs the full width, so the arrows get a line of their own.
        boolean stacked = KeepADBUiKit.stacksTitleAndBadge(activity);
        String title = activity.getString(shortcut.titleRes);
        if (!stacked) list.addView(line);
        addSwitch(stacked ? list : line, shortcut, activity.getString(
                R.string.home_shortcuts_numbered, index + 1, title)).setChecked(true);
        if (stacked) list.addView(line);
        addArrow(line, shortcut, -1, R.drawable.ic_expand_less,
                activity.getString(R.string.home_shortcuts_move_up, title), index > 0);
        addArrow(line, shortcut, 1, R.drawable.ic_expand_more,
                activity.getString(R.string.home_shortcuts_move_down, title), index < count - 1);
    }

    private KeepADBSwitchRow addSwitch(LinearLayout parent, HomeShortcut shortcut, String title) {
        KeepADBSwitchRow row = new KeepADBSwitchRow(activity, title, (view, checked) -> {
            if (checked) HomeShortcuts.add(activity, shortcut);
            else HomeShortcuts.remove(activity, shortcut);
            refresh();
            focus(tag(shortcut));
        });
        row.setTag(tag(shortcut));
        parent.addView(row, parent == list
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void addArrow(LinearLayout line, HomeShortcut shortcut, int step, int iconRes,
            String spoken, boolean enabled) {
        ImageButton arrow = new ImageButton(activity);
        arrow.setImageResource(iconRes);
        arrow.setColorFilter(activity.getColor(R.color.ui_acc));
        arrow.setBackgroundResource(R.drawable.ui_row);
        arrow.setContentDescription(spoken);
        arrow.setTag(tag(shortcut, step));
        arrow.setEnabled(enabled);
        if (!enabled) arrow.setAlpha(0.38f);
        arrow.setOnClickListener(v -> {
            HomeShortcuts.move(activity, shortcut, step);
            refresh();
            // At the end of the list this arrow is off, the other one is not.
            if (!focus(tag(shortcut, step))) focus(tag(shortcut, -step));
        });
        int size = KeepADBUiKit.dp(activity, 48);
        line.addView(arrow, new LinearLayout.LayoutParams(size, size));
    }

    /** The rows were drawn anew; the keyboard and the screen reader stay with the one in use. */
    private boolean focus(String tag) {
        View view = list.findViewWithTag(tag);
        if (view == null || !view.isEnabled()) return false;
        view.requestFocus();
        view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        return true;
    }

    private static String tag(HomeShortcut shortcut) {
        return "shortcut:" + shortcut.id;
    }

    private static String tag(HomeShortcut shortcut, int step) {
        return tag(shortcut) + (step < 0 ? ":up" : ":down");
    }
}
