package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.res.Configuration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * #1465: the up to {@link #MAX} shortcuts the user chose for Home, in their order (H-4). A list the
 * user emptied stays empty; only a list that was never stored reads as the default.
 */
final class HomeShortcuts {
    static final int MAX = 3;
    private static final List<HomeShortcut> DEFAULTS =
            List.of(HomeShortcut.TIMER, HomeShortcut.PROTECTION, HomeShortcut.PAIR_PC);

    private HomeShortcuts() {}

    /** What can be chosen on this device. D-3: a TV has no use for copying a command. */
    static List<HomeShortcut> offered(Context context) {
        List<HomeShortcut> offered = new ArrayList<>(Arrays.asList(HomeShortcut.values()));
        int type = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_TYPE_MASK;
        if (type == Configuration.UI_MODE_TYPE_TELEVISION) offered.remove(HomeShortcut.COPY_COMMAND);
        return offered;
    }

    /** The chosen ones; IDs this version does not know or that repeat are skipped. */
    static List<HomeShortcut> selected(Context context) {
        String stored = KeepADBPreferences.getHomeShortcuts(context);
        if (stored == null) return DEFAULTS;
        List<HomeShortcut> offered = offered(context);
        List<HomeShortcut> selected = new ArrayList<>();
        for (String id : stored.split(",")) {
            for (HomeShortcut shortcut : offered) {
                if (shortcut.id.equals(id.trim()) && !selected.contains(shortcut)
                        && selected.size() < MAX) {
                    selected.add(shortcut);
                }
            }
        }
        return selected;
    }

    /** Whether Home shows the shortcut, so that it does not show the same thing twice (H-3, H-6). */
    static boolean contains(Context context, String id) {
        return selected(context).stream().anyMatch(shortcut -> shortcut.id.equals(id));
    }

    /**
     * Appends it; false, and nothing changed, if it is there already, {@link #MAX} are, or this
     * device does not offer it.
     */
    static boolean add(Context context, HomeShortcut shortcut) {
        List<HomeShortcut> selected = new ArrayList<>(selected(context));
        if (selected.size() >= MAX || selected.contains(shortcut)
                || !offered(context).contains(shortcut)) return false;
        selected.add(shortcut);
        store(context, selected);
        return true;
    }

    /**
     * #1467: which of {@code wanted} Home does not show yet, each with the shortcut it replaces:
     * the last one that is not wanted, or null while a place is free.
     */
    static Map<HomeShortcut, HomeShortcut> additions(Context context, List<HomeShortcut> wanted) {
        List<HomeShortcut> selected = selected(context);
        List<HomeShortcut> others = new ArrayList<>(selected);
        others.removeAll(wanted);
        int free = MAX - selected.size();
        Map<HomeShortcut, HomeShortcut> additions = new LinkedHashMap<>();
        for (HomeShortcut shortcut : wanted) {
            if (selected.contains(shortcut)) continue;
            additions.put(shortcut, free-- > 0 ? null : others.remove(others.size() - 1));
        }
        return additions;
    }

    /** #1467: puts it in the place of {@code replaced}, or at the end without one. */
    static void put(Context context, HomeShortcut shortcut, HomeShortcut replaced) {
        List<HomeShortcut> selected = new ArrayList<>(selected(context));
        int place = selected.indexOf(replaced);
        if (place < 0) {
            add(context, shortcut);
            return;
        }
        selected.set(place, shortcut);
        store(context, selected);
    }

    /** #1467: {@code first} in its order, the others behind it as they were. */
    static void sort(Context context, List<HomeShortcut> first) {
        List<HomeShortcut> selected = selected(context);
        List<HomeShortcut> sorted = new ArrayList<>(first);
        sorted.retainAll(selected);
        for (HomeShortcut shortcut : selected) if (!sorted.contains(shortcut)) sorted.add(shortcut);
        store(context, sorted);
    }

    static void remove(Context context, HomeShortcut shortcut) {
        List<HomeShortcut> selected = new ArrayList<>(selected(context));
        if (selected.remove(shortcut)) store(context, selected);
    }

    /** Swaps it with its neighbour: -1 is towards the first place, 1 towards the last. */
    static void move(Context context, HomeShortcut shortcut, int step) {
        List<HomeShortcut> selected = new ArrayList<>(selected(context));
        int from = selected.indexOf(shortcut);
        int to = from + step;
        if (from < 0 || to < 0 || to >= selected.size()) return;
        Collections.swap(selected, from, to);
        store(context, selected);
    }

    private static void store(Context context, List<HomeShortcut> selected) {
        KeepADBPreferences.setHomeShortcuts(context,
                selected.stream().map(shortcut -> shortcut.id).collect(Collectors.joining(",")));
    }
}
