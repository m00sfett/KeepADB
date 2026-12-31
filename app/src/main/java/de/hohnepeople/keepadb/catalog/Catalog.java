package de.hohnepeople.keepadb.catalog;

import android.content.Context;
import android.content.Intent;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * #1441: the one description of an app's settings, as groups, topics and entries. The overview, the
 * topic pages and the search (#1442) all read it, so a function is described exactly once.
 *
 * <p>These types know nothing about KeepADB itself; the app registers its entries from outside.
 * IDs are stable and never shown: saved state and links may store them. Texts are string resources
 * only, so a stored value (a network name, an address, a key, a URL) cannot reach a search result.
 * Reading the catalog, searching it and building an intent never change a setting.
 */
public final class Catalog {
    /** Reads one state of the app; must not change anything. */
    public interface Condition {
        boolean holds(Context context);
    }

    /** Builds the intent of the page that holds an entry; must not start it. */
    public interface Page {
        Intent intent(Context context);
    }

    /** A heading of the overview. */
    public static final class Group {
        public final String id;
        /** 0 while the app has no string for it yet. */
        public final int titleRes;
        public final List<Topic> topics;

        public Group(String id, int titleRes, Topic... topics) {
            this.id = id;
            this.titleRes = titleRes;
            this.topics = List.of(topics);
        }
    }

    /** One row of the overview and the page behind it. */
    public static final class Topic {
        public final String id;
        /** 0 while the app has no string for it yet. */
        public final int titleRes;
        public final List<Entry> entries;

        public Topic(String id, int titleRes, Entry... entries) {
            this.id = id;
            this.titleRes = titleRes;
            this.entries = List.of(entries);
        }
    }

    /** One function with its exact destination. The chained setters are for registration only. */
    public static final class Entry {
        /** Starts with the ID of its topic and a dot. */
        public final String id;
        public final int titleRes;
        public final Page page;
        /** The control on {@link #page}, or 0 when the intent itself names the target. */
        public final int anchorId;
        private int[] terms = {};
        /** Prerequisite ID to whether it must be satisfied (true) or must not be (false). */
        private final Map<String, Boolean> requires = new LinkedHashMap<>();
        private Condition satisfied;
        private Condition available = context -> true;

        public Entry(String id, int titleRes, Page page, int anchorId) {
            this.id = id;
            this.titleRes = titleRes;
            this.page = page;
            this.anchorId = anchorId;
        }

        /** Strings that describe the purpose or carry synonyms; searched, never shown as a result. */
        public Entry describedBy(int... stringIds) {
            terms = stringIds;
            return this;
        }

        /** IDs of the entries that must be satisfied before this one has an effect. */
        public Entry requires(String... entryIds) {
            for (String id : entryIds) requires.put(id, true);
            return this;
        }

        /** IDs of the entries that lock this one while they are satisfied, i.e. on. */
        public Entry requiresOff(String... entryIds) {
            for (String id : entryIds) requires.put(id, false);
            return this;
        }

        /** When this entry counts as done or on, for the entries that require it. */
        public Entry satisfiedWhen(Condition condition) {
            satisfied = condition;
            return this;
        }

        /**
         * When the control can be used once everything required is satisfied. False hides the entry,
         * e.g. on an old Android or while there is nothing to act on.
         */
        public Entry availableWhen(Condition condition) {
            available = condition;
            return this;
        }

        public int[] terms() {
            return terms.clone();
        }

        public boolean isAvailable(Context context) {
            return available.holds(context);
        }
    }

    /** What the user has to deal with first, and in which direction. */
    public static final class Prerequisite {
        public final Entry entry;
        /** True when {@link #entry} is on and has to be off; false when it still has to be done. */
        public final boolean mustBeOff;

        private Prerequisite(Entry entry, boolean mustBeOff) {
            this.entry = entry;
            this.mustBeOff = mustBeOff;
        }
    }

    public final List<Group> groups;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<Entry, Topic> topics = new HashMap<>();

    /**
     * Fails on a duplicate, misplaced or unresolvable ID and on entries that require each other, so
     * a broken registration never ships.
     */
    public Catalog(Group... groups) {
        this.groups = List.of(groups);
        for (Group group : groups) {
            for (Topic topic : group.topics) {
                for (Entry entry : topic.entries) {
                    if (!entry.id.startsWith(topic.id + ".") || entries.put(entry.id, entry) != null) {
                        throw new IllegalArgumentException("Misplaced or duplicate: " + entry.id);
                    }
                    topics.put(entry, topic);
                }
            }
        }
        for (Entry entry : entries.values()) {
            for (String id : entry.requires.keySet()) {
                if (entries.get(id) == null || entries.get(id).satisfied == null) {
                    throw new IllegalArgumentException(entry.id + " cannot require " + id);
                }
            }
        }
        for (Entry entry : entries.values()) rejectCycle(entry, new HashSet<>());
    }

    private void rejectCycle(Entry entry, Set<Entry> path) {
        if (!path.add(entry)) throw new IllegalArgumentException(entry.id + " requires itself");
        for (String id : entry.requires.keySet()) rejectCycle(entries.get(id), path);
        path.remove(entry);
    }

    /** The entry with this ID, or null: a stored ID may be gone after an update. */
    public Entry entry(String id) {
        return entries.get(id);
    }

    /** The topic that holds {@code entry}; a search result names it. */
    public Topic topicOf(Entry entry) {
        return topics.get(entry);
    }

    /**
     * What the user has to deal with first before {@code entry} has an effect, or null. A result
     * names it by its title and leads to its page; it is never switched on or off from here.
     */
    public Prerequisite unmetPrerequisite(Context context, Entry entry) {
        for (Map.Entry<String, Boolean> requirement : entry.requires.entrySet()) {
            Entry required = entries.get(requirement.getKey());
            boolean needed = requirement.getValue();
            if (required.satisfied.holds(context) == needed) continue;
            Prerequisite first = unmetPrerequisite(context, required);
            return first != null ? first : new Prerequisite(required, !needed);
        }
        return null;
    }

    /**
     * The available entries that contain every word of {@code query} in their title, their terms or
     * the title of their topic; matches in the title come first, otherwise in catalog order. An
     * entry whose unmet prerequisite cannot be used right now is left out: it would lead to a dead
     * end. The language is that of {@code context}.
     */
    public List<Entry> search(Context context, String query) {
        List<Entry> found = new ArrayList<>();
        if (isBlank(query)) return found;
        String[] words = fold(query).trim().split("\\s+");
        int titleMatches = 0;
        for (Entry entry : entries.values()) {
            String title = fold(context.getString(entry.titleRes));
            boolean inTitle = containsAll(title, words);
            // The text first: reading a state can write diagnostics or tidy up stale data.
            if (!inTitle && !containsAll(title + otherText(context, entry), words)) continue;
            if (!entry.isAvailable(context)) continue;
            Prerequisite unmet = unmetPrerequisite(context, entry);
            if (unmet != null && !unmet.entry.isAvailable(context)) continue;
            found.add(inTitle ? titleMatches++ : found.size(), entry);
        }
        return found;
    }

    /** Whether {@code query} holds nothing to search for, e.g. only spaces or a hyphen. */
    public static boolean isBlank(String query) {
        return fold(query).trim().isEmpty();
    }

    private String otherText(Context context, Entry entry) {
        StringBuilder text = new StringBuilder();
        for (int term : entry.terms) text.append('\n').append(fold(context.getString(term)));
        int topicTitle = topics.get(entry).titleRes;
        if (topicTitle != 0) text.append('\n').append(fold(context.getString(topicTitle)));
        return text.toString();
    }

    private static boolean containsAll(String text, String[] words) {
        for (String word : words) {
            if (!text.contains(word)) return false;
        }
        return true;
    }

    /** Accents, Arabic vowel signs and tatweel, hyphens and invisible characters. */
    private static final Pattern IGNORED = Pattern.compile(
            "[\\p{InCombiningDiacriticalMarks}\\u0640\\u064B-\\u065F\\u0670\\p{Pd}\\p{Cf}]");

    /**
     * Reduces a text to what a search compares. Upper case, because it also unites the German sharp
     * s, the Turkish i and the Greek final sigma. Marks of other scripts stay, they change the word.
     */
    static String fold(String text) {
        return IGNORED.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("")
                .toUpperCase(Locale.ROOT);
    }
}
