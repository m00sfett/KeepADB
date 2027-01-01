package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;

import de.hohnepeople.keepadb.catalog.Catalog;

import java.util.ArrayList;

/**
 * #1444: which page of Settings is open, how the user got there and what Back restores. The first
 * place is where Settings was entered on a phone. On TV, the topic list is the first place
 * so that Back can return to it after opening a topic directly.
 *
 * <p>Destinations are the stable IDs of the {@link Catalog}, a topic or an entry. Opening one only
 * shows, scrolls and focuses; it never clicks a control or writes a setting.
 */
final class SettingsNavigation {
    /** ID of a catalog topic or entry. Wins over the older focus extras of the same intent. */
    static final String EXTRA_DESTINATION = "settings_destination";

    /** TV list row to focus when returning from the destination, or when opening the list itself. */
    static final String EXTRA_SOURCE_ROW = "settings_source_row";

    /** The screen that draws the pages. */
    interface Host {
        /**
         * Draws the page of a topic, or the overview for null, before it returns: Android restores
         * unfinished input right after onCreate. {@code target} is the entry the page is opened
         * for, or null; a page that hides its control behind a section opens that section.
         */
        void showPage(String topicId, Catalog.Entry target);

        /** False for a topic whose page is a screen of its own. */
        default boolean hasPage(String topicId) {
            return true;
        }

        /**
         * Scrolls the page shown last. Controls are found again by their XML ID; a row made in code
         * needs a String tag that is unique on its page, e.g. the ID of its topic.
         */
        ScrollView scroller();

        /** The ID of the control that takes the focus for {@code entry}. */
        default int anchor(Catalog.Entry entry) {
            return entry.anchorId;
        }

        default void restoreListState(String sourceRow) {}

        /** Carries view state needed by another screen, without changing settings. */
        default void prepareExternalIntent(Intent intent) {}

        /** Only shows the dialog; resetting stays the user's own tap. */
        void showResetDialog();
    }

    /**
     * Extras of links that notifications of an older version may still hold, and their destination.
     * EXTRA_FOCUS_MISC is missing on purpose: only the catalog used it, for entries of several topics.
     */
    private static final String[][] OLDER_EXTRAS = {
            {SettingsActivity.EXTRA_FOCUS_FORCE, "keep_alive.force"},
            {SettingsActivity.EXTRA_FOCUS_NETWORK, "protection.level"},
            {SettingsActivity.EXTRA_FOCUS_NETWORK_CARD, "protection.current_network"},
            // #966: the switch, not the URL field, whose focus raises the keyboard.
            {SettingsActivity.EXTRA_FOCUS_WEBHOOK, "webhook.switch"},
            {SettingsActivity.EXTRA_FOCUS_WEBHOOK_VPN_HINT, "webhook.vpn_battery"},
            {SettingsActivity.EXTRA_FOCUS_DETAILS, "privacy.notifications"},
            {SettingsActivity.EXTRA_FOCUS_PRIVACY, "privacy"},
            {SettingsActivity.EXTRA_FOCUS_AUTOMATION, "automation.access"},
            {SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS, "diagnostics"},
            {SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, "connection.pairing_expiry"},
            {SettingsActivity.EXTRA_FOCUS_FIXED_PORT, "connection.fixed_port"},
            {SettingsActivity.EXTRA_SHOW_RESET, "diagnostics.reset"},
    };

    private static final String STATE_PLACES = "settings_places";

    // Keys of one place.
    private static final String TOPIC = "topic";
    /** The entry to show, until the page was laid out and it was. */
    private static final String TARGET = "target";
    private static final String SCROLL = "scroll";
    private static final String SOURCE_ROW = "source_row";
    private static final String FOCUS = "focus";
    private static final String FOCUS_VISIBLE = "focus_visible";
    /** The control nearest to the upper edge and its distance: survives a different line wrap. */
    private static final String EDGE = "edge";
    private static final String EDGE_OFFSET = "edge_offset";

    private final Activity activity;
    private final Catalog catalog;
    private final Host host;
    private final boolean television;
    /** The way back; the last one is open. */
    private final ArrayList<Bundle> places = new ArrayList<>();
    /** False until the open page was laid out and its position applied. */
    private boolean settled;
    /** The row that led to another screen, until the user is back from there. */
    private View leftFrom;

    SettingsNavigation(Activity activity, Catalog catalog, Host host) {
        this.activity = activity;
        this.catalog = catalog;
        this.host = host;
        television = TelevisionUi.isTelevision(activity);
    }

    /** The destination an intent asks for, or null for the overview. */
    static String destination(Intent intent) {
        String id = intent.getStringExtra(EXTRA_DESTINATION);
        if (id != null) return id;
        for (String[] older : OLDER_EXTRAS) {
            if (intent.hasExtra(older[0])) return older[1];
        }
        return null;
    }

    /**
     * For the other screens an entry can be on, last in their onCreate: scrolls to and focuses the
     * control the intent names, once.
     */
    static void reveal(Activity activity, Catalog catalog, Bundle saved) {
        if (saved != null) return;
        String id = activity.getIntent().getStringExtra(EXTRA_DESTINATION);
        Catalog.Entry entry = id == null ? null : catalog.entry(id);
        View target = entry == null ? null : activity.findViewById(entry.anchorId);
        if (target == null) return;
        target.post(() -> {
            if (target.isShown()) ReviewTargetFocus.request(target);
        });
    }

    /** Last in onCreate. May finish the activity when the link leads to another screen. */
    void start(Bundle saved) {
        ArrayList<Bundle> before =
                saved == null ? null : saved.getParcelableArrayList(STATE_PLACES);
        if (before != null) {
            places.addAll(before);
            // An update may have removed a topic while the state was stored.
            places.removeIf(place -> place.getString(TOPIC) != null
                    && topic(place.getString(TOPIC)) == null);
        }
        if (!places.isEmpty()) {
            show();
            return;
        }
        if (television) {
            push(null);
            show();
        }
        follow(activity.getIntent());
        if (places.isEmpty()) {
            push(null);
            show();
        }
    }

    /** A link that reached the open page (FLAG_ACTIVITY_SINGLE_TOP); the page stays the way back. */
    void onNewIntent(Intent intent) {
        follow(intent);
    }

    private void follow(Intent intent) {
        String id = destination(intent);
        String row = television ? intent.getStringExtra(EXTRA_SOURCE_ROW) : null;
        if (id != null) {
            open(id, null, row);
        } else if (row != null) {
            returnToTopicList(null, row);
            show();
        }
        if (intent.hasExtra(SettingsActivity.EXTRA_SHOW_RESET)) host.showResetDialog();
    }

    /**
     * Opens a topic or an entry, in place or on the screen it is on.
     *
     * @param from the row that was used, focused again on Back; null if none was
     */
    void open(String id, View from) {
        Object tag = from == null ? null : from.getTag();
        String row = tag instanceof String && ((String) tag).startsWith("search:") ? (String) tag : null;
        open(id, from, row);
    }

    private void open(String id, View from, String sourceRow) {
        Catalog.Entry entry = catalog.entry(id);
        String topicId = entry != null ? catalog.topicOf(entry).id : id;
        Catalog.Topic topic = topic(topicId);
        if (topic == null) return;
        String returnRow = sourceRow == null ? "topic:" + topicId : sourceRow;
        // The entries of a topic with a screen of its own know that screen.
        Catalog.Entry onPage = entry == null && !host.hasPage(topicId) ? topic.entries.get(0) : entry;
        if (onPage != null) {
            Intent page = onPage.page.intent(activity);
            if (!activity.getClass().getName().equals(page.getComponent().getClassName())) {
                if (entry != null) page.putExtra(EXTRA_DESTINATION, id);
                if (television) {
                    returnToTopicList(from, returnRow);
                    show();
                }
                leftFrom = from;
                if (!places.isEmpty()) host.prepareExternalIntent(page);
                activity.startActivity(page);
                // Back then returns to the origin, not to a Settings page nobody asked for (#959).
                if (places.isEmpty()) activity.finish();
                return;
            }
        }
        if (television) {
            if (topicId.equals(current().getString(TOPIC))) {
                if (sourceRow != null) places.get(0).putString(SOURCE_ROW, sourceRow);
                current().putString(TARGET, entry == null ? null : id);
                show();
                return;
            }
            returnToTopicList(from, returnRow);
        } else if (!places.isEmpty()) {
            capture(from);
            if (from != null && from.getTag() instanceof String) {
                String tag = (String) from.getTag();
                if (tag.startsWith("topic:") || tag.startsWith("search:")) {
                    current().putString(SOURCE_ROW, tag);
                }
            }
            if (topicId.equals(current().getString(TOPIC))) {
                if (entry == null) return;
                current().putString(TARGET, id);
                show();
                return;
            }
        }
        places.removeIf(place -> topicId.equals(place.getString(TOPIC)));
        push(topicId);
        if (entry != null) current().putString(TARGET, id);
        show();
    }

    /** Keep one level of detail on TV, regardless of how it was opened. */
    private void returnToTopicList(View from, String row) {
        if (places.size() == 1) capture(from);
        places.subList(1, places.size()).clear();
        current().putString(SOURCE_ROW, row);
    }

    /** One place back. False when there is none: the activity then finishes. */
    boolean back() {
        if (places.size() < 2) return false;
        places.remove(places.size() - 1);
        show();
        return true;
    }

    void onResume() {
        leftFrom = null;
    }

    /** From onSaveInstanceState. */
    void save(Bundle out) {
        if (places.isEmpty()) return;
        capture(leftFrom);
        out.putParcelableArrayList(STATE_PLACES, new ArrayList<>(places));
    }

    private Bundle current() {
        return places.get(places.size() - 1);
    }

    private void push(String topicId) {
        Bundle place = new Bundle();
        place.putString(TOPIC, topicId);
        places.add(place);
    }

    private Catalog.Topic topic(String id) {
        for (Catalog.Group group : catalog.groups) {
            for (Catalog.Topic topic : group.topics) {
                if (topic.id.equals(id)) return topic;
            }
        }
        return null;
    }

    private void show() {
        Bundle place = current();
        leftFrom = null;
        settled = false;
        String target = place.getString(TARGET);
        host.showPage(place.getString(TOPIC), target == null ? null : catalog.entry(target));
        ScrollView scroller = host.scroller();
        Catalog.Topic topic = topic(place.getString(TOPIC));
        // The window stays the same, so a screen reader learns about the new page from this.
        scroller.setAccessibilityPaneTitle(activity.getString(
                topic == null || topic.titleRes == 0 ? R.string.action_settings : topic.titleRes));
        // After the layout, and after Android restored its own scroll position and focus.
        scroller.post(() -> {
            if (settled || current() != place || activity.isDestroyed()) return;
            settled = true;
            if (target == null) {
                restore(scroller, place);
                // Only after the compact detail has restored its own position and focus.
                host.restoreListState(place.getString(SOURCE_ROW));
            } else {
                reveal(scroller, place, target);
            }
            if (television && topic != null
                    && (scroller.findFocus() == null || scroller.isFocused())) {
                View content = scroller.findViewById(R.id.settings_pages);
                if (content != null && !TelevisionUi.focusFirstControl(content)) {
                    content.getViewTreeObserver().addOnGlobalLayoutListener(
                            new ViewTreeObserver.OnGlobalLayoutListener() {
                                @Override public void onGlobalLayout() {
                                    content.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                                    if (!activity.isDestroyed() && current() == place
                                            && content.findFocus() == null) {
                                        TelevisionUi.focusFirstControl(content);
                                    }
                                }
                            });
                }
            }
        });
    }

    private void reveal(ScrollView scroller, Bundle place, String id) {
        place.remove(TARGET);
        Catalog.Entry entry = catalog.entry(id);
        View target = entry == null ? null : scroller.findViewById(host.anchor(entry));
        if (target == null || !target.isShown()) {
            // E.g. an option whose parent is off: its page explains that from the top.
            scroller.scrollTo(0, 0);
            return;
        }
        scroller.scrollTo(0, top(scroller, target));
        ReviewTargetFocus.request(target);
    }

    private void restore(ScrollView scroller, Bundle place) {
        View focus = find(scroller, place, FOCUS);
        if (focus != null && focus.isShown()) {
            // A link may have made a plain text focusable; the new instance does not know that.
            focus.setFocusable(true);
            // Not from touch: nobody who taps gets a focus frame or a keyboard they did not have.
            focus.requestFocus();
            focus.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
        View edge = find(scroller, place, EDGE);
        scroller.scrollTo(0, edge != null && edge.isShown()
                ? top(scroller, edge) + place.getInt(EDGE_OFFSET) : place.getInt(SCROLL));
        if (focus != null && place.getBoolean(FOCUS_VISIBLE)) {
            focus.requestRectangleOnScreen(
                    new Rect(0, 0, focus.getWidth(), focus.getHeight()), true);
        }
    }

    /**
     * Notes scroll position and focus of the open page. While they were not applied yet, the noted
     * ones stay and only a row that was used replaces the focus or the target.
     */
    private void capture(View from) {
        ScrollView scroller = host.scroller();
        if (!settled) {
            if (from == null) return;
            Bundle place = current();
            for (String key : new String[]{TARGET, FOCUS, FOCUS_VISIBLE}) place.remove(key);
            // Who used the row saw it, whatever the noted scroll position shows.
            if (put(scroller, place, FOCUS, from)) place.putBoolean(FOCUS_VISIBLE, true);
            return;
        }
        Bundle place = new Bundle();
        place.putString(TOPIC, current().getString(TOPIC));
        if (television) place.putString(SOURCE_ROW, current().getString(SOURCE_ROW));
        int scroll = scroller.getScrollY();
        place.putInt(SCROLL, scroll);

        View focus = from != null ? from : screenReaderFocus(scroller);
        if (focus == null) focus = scroller.findFocus();
        if (focus != null && focus != scroller && put(scroller, place, FOCUS, focus)) {
            int top = top(scroller, focus);
            place.putBoolean(FOCUS_VISIBLE, top >= scroll
                    && top + focus.getHeight() <= scroll + scroller.getHeight());
        }
        // At the very top the first control must not pull the page down after a resize.
        if (scroll > 0) noteEdge(scroller, scroller, place, scroll);
        places.set(places.size() - 1, place);
    }

    static View screenReaderFocus(View view) {
        if (view.isAccessibilityFocused()) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = screenReaderFocus(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void noteEdge(ScrollView scroller, ViewGroup group, Bundle place, int scroll) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            int offset = scroll - top(scroller, child);
            if ((!place.containsKey(EDGE)
                    || Math.abs(offset) < Math.abs(place.getInt(EDGE_OFFSET)))
                    && put(scroller, place, EDGE, child)) {
                place.putInt(EDGE_OFFSET, offset);
            }
            if (child instanceof ViewGroup) noteEdge(scroller, (ViewGroup) child, place, scroll);
        }
    }

    /** Stores how to find {@code view} again. False, and nothing changed, if there is no way. */
    private static boolean put(ScrollView scroller, Bundle place, String key, View view) {
        if (view.getTag() instanceof String) {
            String tag = (String) view.getTag();
            if (scroller.findViewWithTag(tag) != view) return false;
            place.putString(key, tag);
            return true;
        }
        // IDs from View.generateViewId() have no package byte and differ in the next instance.
        int id = view.getId();
        if (id == View.NO_ID || id >>> 24 == 0 || scroller.findViewById(id) != view) return false;
        place.putInt(key, id);
        return true;
    }

    @SuppressWarnings("deprecation") // The untyped read tells a tag from an ID.
    private static View find(ScrollView scroller, Bundle place, String key) {
        Object name = place.get(key);
        if (name instanceof Integer) return scroller.findViewById((Integer) name);
        return name == null ? null : scroller.findViewWithTag(name);
    }

    private static int top(ScrollView scroller, View view) {
        Rect rect = new Rect();
        view.getDrawingRect(rect);
        scroller.offsetDescendantRectToMyCoords(view, rect);
        return rect.top;
    }
}
