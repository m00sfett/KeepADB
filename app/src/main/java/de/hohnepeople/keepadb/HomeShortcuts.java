package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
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
        if (TelevisionUi.isTelevision(context)) offered.remove(HomeShortcut.COPY_COMMAND);
        if (!WebhookUrlCodec.isValid(KeepADBPreferences.getRegisterWebhookUrl(context))) {
            offered.remove(HomeShortcut.WEBHOOK);
        }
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

    /**
     * #1467: Home once the {@code accepted} ones of {@link #additions} took their places. A
     * selection the user never changed then follows the order of {@code wanted}; an own one stays.
     */
    static List<HomeShortcut> after(Context context, List<HomeShortcut> wanted,
                                    Collection<HomeShortcut> accepted) {
        List<HomeShortcut> after = new ArrayList<>(selected(context));
        additions(context, wanted).forEach((shortcut, replaced) -> {
            if (!accepted.contains(shortcut)) return;
            int place = after.indexOf(replaced);
            if (place < 0) after.add(shortcut);
            else after.set(place, shortcut);
        });
        if (accepted.isEmpty() || KeepADBPreferences.getHomeShortcuts(context) != null) return after;
        List<HomeShortcut> sorted = new ArrayList<>(wanted);
        sorted.retainAll(after);
        after.removeAll(sorted);
        sorted.addAll(after);
        return sorted;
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

    static void store(Context context, List<HomeShortcut> selected) {
        List<HomeShortcut> saved = new ArrayList<>(selected);
        String stored = KeepADBPreferences.getHomeShortcuts(context);
        if (stored != null && !offered(context).contains(HomeShortcut.WEBHOOK)
                && !saved.contains(HomeShortcut.WEBHOOK) && saved.size() < MAX) {
            List<String> previous = Arrays.stream(stored.split(","))
                    .map(String::trim).collect(Collectors.toList());
            int position = previous.indexOf(HomeShortcut.WEBHOOK.id);
            if (position >= 0) saved.add(Math.min(position, saved.size()), HomeShortcut.WEBHOOK);
        }
        KeepADBPreferences.setHomeShortcuts(context,
                saved.stream().map(shortcut -> shortcut.id).collect(Collectors.joining(",")));
    }
}
