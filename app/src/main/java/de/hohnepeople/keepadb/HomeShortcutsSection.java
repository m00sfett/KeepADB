package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1465: the chosen shortcuts as tiles on Home, or "Add action" when there are none (H-4). It fills
 * the container it is given; the screen calls {@link #refresh} whenever it redraws, also from its
 * timer tick, which keeps the time left current.
 */
final class HomeShortcutsSection {
    private final Activity activity;
    private final ViewGroup container;
    private final Runnable onChanged;
    private final List<Button> tiles = new ArrayList<>();
    /** What {@link #container} shows; null before the first draw. */
    private List<HomeShortcut> shown;
    private static final String STATE_CONNECT_HELP = "home_shortcuts_connect_help";
    /** The open connect help, or null. */
    private AlertDialog connectHelp;

    /**
     * @param container holds nothing but this section
     * @param onChanged told after a tap, which may have started the timer
     */
    HomeShortcutsSection(Activity activity, ViewGroup container, Runnable onChanged) {
        this.activity = activity;
        this.container = container;
        this.onChanged = onChanged;
    }

    /** Draws the stored choice and the current state; unchanged tiles stay and keep the focus. */
    void refresh() {
        List<HomeShortcut> selected = HomeShortcuts.selected(activity);
        if (!selected.equals(shown)) {
            build(selected);
            shown = selected;
        }
        for (int i = 0; i < tiles.size(); i++) bind(tiles.get(i), selected.get(i));
        // #1066: the screen may hide addresses again; the open help must follow.
        KeepADBConnectHelp.refresh(connectHelp);
    }

    /** The open help survives a rotation: call from onSaveInstanceState. */
    void save(Bundle out) {
        out.putBoolean(STATE_CONNECT_HELP, connectHelp != null && connectHelp.isShowing());
    }

    /** Call from onCreate. */
    void restore(Bundle saved) {
        if (saved != null && saved.getBoolean(STATE_CONNECT_HELP)) showConnectHelp();
    }

    /** Call from onDestroy, so the help does not leak its window. */
    void destroy() {
        if (connectHelp != null) connectHelp.dismiss();
        connectHelp = null;
    }

    /** #1443: the one connect help of the screen; the pairing row below opens it too. */
    void showConnectHelp() {
        if (connectHelp != null && connectHelp.isShowing()) return;
        AlertDialog help = KeepADBConnectHelp.show(activity);
        connectHelp = help;
        help.setOnDismissListener(d -> {
            if (connectHelp != d) return;
            connectHelp = null;
            onChanged.run(); // #1467: a confirmed pairing brings the shortcut offer
        });
    }

    private void build(List<HomeShortcut> selected) {
        container.removeAllViews();
        tiles.clear();
        if (selected.isEmpty()) {
            container.addView(KeepADBUiKit.emptyState(activity,
                    activity.getString(R.string.home_shortcuts_empty),
                    activity.getString(R.string.home_shortcuts_add),
                    v -> HomeShortcut.openSettings(activity, "home.shortcuts")));
            return;
        }
        // D-2: large text needs the full width.
        boolean rows = KeepADBUiKit.stacksTitleAndBadge(activity);
        LinearLayout line = new LinearLayout(activity);
        line.setOrientation(rows ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        line.setBaselineAligned(false);
        line.setClipChildren(false);
        int gap = KeepADBUiKit.dp(activity, 8);
        for (HomeShortcut shortcut : selected) {
            Button tile = KeepADBUiKit.shortcutTile(activity, shortcut.iconRes, "", "", null);
            tile.setTag(shortcut);
            LinearLayout.LayoutParams params = rows
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            // In a line, the first lines of text stay level when one label wraps.
            if (rows) iconAtStart(tile);
            else {
                tile.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                tile.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tile.setLetterSpacing(0);
                int side = KeepADBUiKit.dp(activity, 4);
                tile.setPadding(side, tile.getPaddingTop(), side, tile.getPaddingBottom());
            }
            if (!tiles.isEmpty()) {
                if (rows) params.topMargin = gap;
                else params.setMarginStart(gap);
            }
            // Its tap can switch Wifi-ADB on.
            if (shortcut == HomeShortcut.TIMER) KeepADBTouchGuard.guard(tile);
            line.addView(tile, params);
            tiles.add(tile);
        }
        container.addView(line, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void iconAtStart(Button tile) {
        Drawable icon = tile.getCompoundDrawables()[1];
        tile.setCompoundDrawables(null, null, null, null);
        tile.setCompoundDrawablesRelative(icon, null, null, null);
        tile.setCompoundDrawablePadding(KeepADBUiKit.dp(tile.getContext(), 8));
        tile.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    }

    private void bind(Button tile, HomeShortcut shortcut) {
        // Before the texts: should the timer end in between, the tap is the harmless one.
        Runnable command = shortcut.command(activity, this::showConnectHelp);
        tile.setOnClickListener(v -> {
            command.run();
            refresh();
            onChanged.run();
        });
        String label = shortcut.label(activity);
        String spoken = shortcut.action(activity);
        int reason = shortcut.unavailableReason(activity);
        if (reason != 0) {
            spoken = activity.getString(R.string.home_shortcut_unavailable_spoken, label,
                    activity.getString(reason));
            label += "\n" + activity.getString(R.string.home_shortcut_unavailable);
        }
        if (!TextUtils.equals(tile.getText(), label)) tile.setText(label);
        if (!TextUtils.equals(tile.getContentDescription(), spoken)) {
            tile.setContentDescription(spoken);
        }
    }
}
