package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.EnumMap;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Serialized, additive display state. It never changes a protection or ADB preference. */
final class KeepADBWarningState {
    static final Object LOCK = new Object();
    static final String KEY = "warnings_v1_state";
    static final String FORCE_EPISODE = "warnings_force_episode";
    static final String FORCE_FINGERPRINT = "warnings_force_fingerprint";
    enum Card { SYSTEM, FORCE, FIXED_PORT, LESS_SECURE, PAUSED, LIMITED }
    enum Reason {
        SYSTEM_PERMISSION("system_permission", Card.SYSTEM, true, false,
                R.string.home_warning_system_title),
        FORCE_MODE("force_mode", Card.FORCE, true, false, R.string.force_card_title),
        // #1069: a failed teardown of the fixed TCP port; not mutable, like the other critical ones.
        FIXED_PORT_TEARDOWN_FAILED("fixed_port_teardown_failed", Card.FIXED_PORT, true, false,
                R.string.fixed_port_teardown_failed_title),
        PROTECTION_ALL_WIFI("protection_all_wifi", Card.LESS_SECURE, true, true,
                R.string.network_mode_option_all_wifi),
        // #904: never active any more (details in notifications are the default now). The id stays
        // so a state saved by an earlier version, which may name it, remains valid and writable. Not
        // mutable, so the mute list does not offer a switch for a reason that cannot occur.
        NOTIFICATION_DETAILS("notification_details", Card.LESS_SECURE, true, false,
                R.string.privacy_notifications_title),
        WEBHOOK_CLEARTEXT("webhook_cleartext", Card.LESS_SECURE, true, true,
                R.string.settings_webhook_cleartext_warning),
        // #1120: Android's ADB authorization timeout is off, so paired computers never expire.
        PAIRING_TIMEOUT_OFF("pairing_timeout_off", Card.LESS_SECURE, true, true,
                R.string.pairing_timeout_warning_label),
        // #1268: the user kept a pairing key for "Reset App".
        RESET_KEY_STORED("reset_key_stored", Card.LESS_SECURE, true, true,
                R.string.reset_key_warning_label),
        NETWORK_IDENTITY_UNAVAILABLE("network_identity_unavailable", Card.PAUSED, false, true,
                R.string.home_warning_paused_title),
        NOTIFICATIONS_MISSING("notifications_missing", Card.LIMITED, false, true,
                R.string.notification_permission_panel_title),
        BACKGROUND_LOCATION_MISSING("background_location_missing", Card.LIMITED, false, true,
                R.string.onboarding_perm_background_title),
        BATTERY_EXEMPTION_MISSING("battery_exemption_missing", Card.LIMITED, false, true,
                R.string.onboarding_perm_battery_title);
        final String id;
        final Card card;
        final boolean security;
        final boolean mutable;
        final int label;
        Reason(String id, Card card, boolean security, boolean mutable, int label) {
            this.id = id; this.card = card; this.security = security;
            this.mutable = mutable; this.label = label;
        }
    }
    /**
     * #1466 (W-5): warnings read live, which can be neither dismissed nor muted. They are no
     * {@link Reason}: older versions reject a stored state that names a reason they do not know.
     */
    enum Live {
        FIXED_PORT_ACTIVE("fixed_port_active"),
        NETWORK_UNKNOWN("network_unknown"),
        NETWORK_BLOCKED("network_blocked");
        /** Holds the {@link KeepADBWarningState#token} of the last episode that was spoken, while the cause lasts. */
        final String announcedKey;
        Live(String id) { announcedKey = "live_announced_" + id; }
    }
    static final class Snapshot {
        final Set<Reason> active;
        final Set<Reason> muted;
        final Set<Card> visible;
        final Set<Live> live;
        final String forceEpisode;
        final Map<Reason, String> reasonEpisodes;
        Snapshot(Set<Reason> active, Set<Reason> muted, Set<Card> visible, Set<Live> live,
                String episode, Map<Reason, String> reasonEpisodes) {
            this.active = Collections.unmodifiableSet(EnumSet.copyOf(active));
            this.muted = Collections.unmodifiableSet(EnumSet.copyOf(muted));
            this.visible = Collections.unmodifiableSet(EnumSet.copyOf(visible));
            this.live = Collections.unmodifiableSet(EnumSet.copyOf(live));
            this.forceEpisode = episode;
            this.reasonEpisodes = Collections.unmodifiableMap(new EnumMap<>(reasonEpisodes));
        }
        Set<Reason> reasons(Card card) {
            Set<Reason> result = EnumSet.noneOf(Reason.class);
            for (Reason reason : active) if (reason.card == card && !muted.contains(reason)) {
                result.add(reason);
            }
            return result;
        }
        List<Reason> security() {
            List<Reason> result = new ArrayList<>();
            for (Reason reason : active) if (reason.security && !muted.contains(reason)) result.add(reason);
            return result;
        }
    }
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
    private static boolean writable(SharedPreferences prefs) {
        if (!prefs.contains(KEY)) return true;
        try {
            JSONObject state = new JSONObject(prefs.getString(KEY, ""));
            Object schema = state.opt("schema");
            if (!(schema instanceof Number) || ((Number) schema).doubleValue() != 1d) return false;
            java.util.Iterator<String> keys = state.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key.equals("muted") || key.endsWith("_observed") || key.endsWith("_dismissed")) {
                    Object value = state.get(key);
                    if (!(value instanceof String)) return false;
                    for (String id : ((String) value).split("\\|")) {
                        if (id.isEmpty()) continue;
                        boolean known = false;
                        for (Reason reason : Reason.values()) if (reason.id.equals(id)) known = true;
                        if (!known) return false;
                    }
                }
            }
            return true;
        } catch (Exception invalid) { return false; }
    }
    private static JSONObject read(SharedPreferences prefs) {
        if (!writable(prefs)) return new JSONObject();
        try {
            JSONObject state = new JSONObject(prefs.getString(KEY, "{}"));
            return state.optInt("schema") == 1 ? state : new JSONObject();
        } catch (Exception invalid) { return new JSONObject(); }
    }
    private static String string(SharedPreferences prefs, String key) {
        try {
            String value = prefs.getString(key, "");
            return value == null ? "" : value;
        } catch (ClassCastException invalid) { return ""; }
    }
    private static Set<Reason> decode(String signature, Card card, boolean mutes) {
        Set<Reason> result = EnumSet.noneOf(Reason.class);
        if (signature == null) return result;
        for (Reason reason : Reason.values()) {
            if ((card == null || reason.card == card) && (!mutes || reason.mutable)) {
                for (String id : signature.split("\\|")) if (reason.id.equals(id)) result.add(reason);
            }
        }
        return result;
    }
    private static String signature(Set<Reason> reasons) {
        Set<String> ids = new TreeSet<>();
        for (Reason reason : reasons) ids.add(reason.id);
        return String.join("|", ids);
    }
    private static void put(JSONObject state, String key, Object value) {
        try { state.put(key, value); } catch (org.json.JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    private static boolean save(SharedPreferences prefs, JSONObject state) {
        if (!writable(prefs)) return false;
        put(state, "schema", 1);
        return prefs.edit().putString(KEY, state.toString()).commit();
    }
    /** Unknown force writes are a new conservative episode; known rebases preserve the token. */
    static SharedPreferences.Editor forceWrite(SharedPreferences prefs,
            SharedPreferences.Editor editor, String oldState, String newState, boolean activation) {
        String previous = string(prefs, FORCE_FINGERPRINT);
        boolean known = previous.equals(fingerprint(oldState));
        if (activation || !known || string(prefs, FORCE_EPISODE).isEmpty()) {
            editor.putString(FORCE_EPISODE, UUID.randomUUID().toString());
        }
        return editor.putString(FORCE_FINGERPRINT, fingerprint(newState));
    }
    private static String fingerprint(String raw) {
        try {
            byte[] bytes = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((raw == null ? "" : raw).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    static Snapshot observe(Context context) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            JSONObject state = read(prefs);
            Set<Reason> active = KeepADBHomeWarnings.reasons(context);
            Set<Reason> muted = decode(state.optString("muted"), null, true);
            String episode = string(prefs, FORCE_EPISODE);
            if (active.contains(Reason.FORCE_MODE)) {
                String raw = string(prefs, KeepADBForceMode.KEY_STATE);
                if (episode.isEmpty() || !string(prefs, FORCE_FINGERPRINT).equals(fingerprint(raw))) {
                    episode = UUID.randomUUID().toString();
                    // If persistence fails, the current read still displays force conservatively.
                    prefs.edit().putString(FORCE_EPISODE, episode)
                            .putString(FORCE_FINGERPRINT, fingerprint(raw)).commit();
                }
            }
            Set<Live> live = KeepADBHomeWarnings.live(context, active);
            Set<Card> visible = EnumSet.noneOf(Card.class);
            Map<Reason, String> reasonEpisodes = new EnumMap<>(Reason.class);
            for (Card card : Card.values()) {
                String key = card.name();
                Set<Reason> current = EnumSet.noneOf(Reason.class);
                for (Reason reason : active) if (reason.card == card) current.add(reason);
                Set<Reason> observed = decode(state.optString(key + "_observed"), card, false);
                for (Reason reason : current) {
                    String episodeKey = "reason_episode_" + reason.id;
                    String reasonEpisode = state.optString(episodeKey);
                    if (!observed.contains(reason) || reasonEpisode == null || reasonEpisode.isEmpty()) {
                        reasonEpisode = UUID.randomUUID().toString();
                        put(state, episodeKey, reasonEpisode);
                    }
                    reasonEpisodes.put(reason, reasonEpisode);
                }
                Set<Reason> acknowledged = decode(state.optString(key + "_dismissed"), card, false);
                acknowledged.retainAll(current);
                // #1466: 1.18.0 could still store one for the missing grant and Force mode.
                if (!dismissible(card)) acknowledged.clear();
                put(state, key + "_observed", signature(current));
                put(state, key + "_dismissed", signature(acknowledged));
                Set<Reason> eligible = EnumSet.copyOf(current);
                eligible.removeAll(muted);
                if (!eligible.isEmpty() && !acknowledged.containsAll(eligible)) visible.add(card);
            }
            for (Live warning : Live.values()) {
                if (!live.contains(warning)) state.remove(warning.announcedKey);
            }
            if (!save(prefs, state)) {
                // Failed storage must not hide a critical warning.
                if (active.contains(Reason.SYSTEM_PERMISSION)) visible.add(Card.SYSTEM);
                if (active.contains(Reason.FORCE_MODE)) visible.add(Card.FORCE);
            }
            // Suppression is applied only after recording all raw causes.
            if (active.contains(Reason.SYSTEM_PERMISSION)) {
                visible.remove(Card.PAUSED); visible.remove(Card.LIMITED);
            } else if (active.contains(Reason.NETWORK_IDENTITY_UNAVAILABLE)) {
                visible.remove(Card.LIMITED);
            }
            return new Snapshot(active, muted, visible, live, episode, reasonEpisodes);
        }
    }
    static boolean dismiss(Context context, Card card, Snapshot shown) {
        if (!dismissible(card)) return false;
        synchronized (LOCK) {
            Snapshot current = observe(context);
            JSONObject state = read(prefs(context));
            Set<Reason> acknowledged = shown.reasons(card);
            acknowledged.retainAll(current.active);
            acknowledged.removeIf(reason -> !sameEpisode(shown, current, reason));
            put(state, card.name() + "_dismissed", signature(acknowledged));
            return save(prefs(context), state);
        }
    }
    /** #1069, #1466: a missing grant, Force mode and a port that may be open show until resolved. */
    static boolean dismissible(Card card) {
        return card != Card.SYSTEM && card != Card.FORCE && card != Card.FIXED_PORT;
    }

    static boolean undo(Context context, Card card, Snapshot shown) {
        synchronized (LOCK) {
            Snapshot current = observe(context);
            JSONObject state = read(prefs(context));
            Set<Reason> acknowledged = decode(state.optString(card.name() + "_dismissed"), card, false);
            for (Reason reason : shown.reasons(card)) {
                if (sameEpisode(shown, current, reason)) acknowledged.remove(reason);
            }
            put(state, card.name() + "_dismissed", signature(acknowledged));
            return save(prefs(context), state);
        }
    }
    /** Spoken while the stored state is unusable; its episodes are new at every read then. */
    private static final Set<Reason> SPOKEN_UNSTORED = EnumSet.noneOf(Reason.class);
    private static final Set<Live> LIVE_SPOKEN_UNSTORED = EnumSet.noneOf(Live.class);

    /**
     * #1464: the reasons of a shown card whose episode no screen reader has spoken yet. They count
     * as spoken from now on, also after the end of the process, so call it only when the
     * announcement goes out. An outdated snapshot claims nothing and never creates the state.
     */
    static Set<Reason> claimAnnouncement(Context context, Card card, Snapshot shown) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            Set<Reason> news = shown.reasons(card);
            if (!prefs.contains(KEY)) return Collections.emptySet();
            if (!writable(prefs)) {
                news.retainAll(KeepADBHomeWarnings.reasons(context));
                news.removeIf(reason -> !SPOKEN_UNSTORED.add(reason));
                return news;
            }
            JSONObject state = read(prefs);
            // The row may have waited for window focus. Episode tokens outlive the reason.
            news.retainAll(decode(state.optString(card.name() + "_observed"), card, false));
            news.removeAll(decode(state.optString("muted"), card, true));
            if (dismissible(card)) {
                news.removeAll(decode(state.optString(card.name() + "_dismissed"), card, false));
            }
            news.removeIf(reason -> {
                boolean force = reason == Reason.FORCE_MODE;
                String episode = force ? shown.forceEpisode : shown.reasonEpisodes.get(reason);
                String current = force ? string(prefs, FORCE_EPISODE)
                        : state.optString("reason_episode_" + reason.id);
                String key = "reason_announced_" + reason.id;
                return !current.equals(episode) || current.equals(state.optString(key));
            });
            // A timer can expire even before the next observation. Only recheck pending speech.
            if (news.isEmpty()) return news;
            news.retainAll(KeepADBHomeWarnings.reasons(context));
            for (Reason reason : news) {
                put(state, "reason_announced_" + reason.id, reason == Reason.FORCE_MODE
                        ? shown.forceEpisode : shown.reasonEpisodes.get(reason));
            }
            // apply(): this runs while Home draws. A lost write only repeats the announcement.
            if (!news.isEmpty()) prefs.edit().putString(KEY, state.toString()).apply();
            return news;
        }
    }
    /** "salt:hash", so the stored state never names the network (SECURITY.md). */
    private static String token(String salt, String episode) {
        return salt + ":" + fingerprint(salt + episode);
    }
    /** {@link #claimAnnouncement} for a live warning. */
    static boolean claimAnnouncement(Context context, Live warning) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (!prefs.contains(KEY) || !KeepADBHomeWarnings.live(context,
                    KeepADBHomeWarnings.reasons(context)).contains(warning)) return false;
            if (!writable(prefs)) return LIVE_SPOKEN_UNSTORED.add(warning);
            JSONObject state = read(prefs);
            String episode = KeepADBHomeWarnings.liveEpisode(context, warning);
            String spoken = state.optString(warning.announcedKey);
            if (spoken.equals(token(spoken.split(":", 2)[0], episode))) return false;
            put(state, warning.announcedKey, token(UUID.randomUUID().toString(), episode));
            prefs.edit().putString(KEY, state.toString()).apply();
            return true;
        }
    }
    static boolean mute(Context context, Reason reason, boolean muted) {
        if (!reason.mutable) return false;
        synchronized (LOCK) {
            observe(context);
            SharedPreferences prefs = prefs(context);
            JSONObject state = read(prefs);
            Set<Reason> reasons = decode(state.optString("muted"), null, true);
            if (muted) reasons.add(reason); else reasons.remove(reason);
            put(state, "muted", signature(reasons));
            if (!muted) {
                String key = reason.card.name() + "_dismissed";
                Set<Reason> acknowledged = decode(state.optString(key), reason.card, false);
                acknowledged.remove(reason);
                put(state, key, signature(acknowledged));
            }
            return save(prefs, state);
        }
    }
    /** The feedback action cannot mute a reason that was never shown or has since gone away. */
    static boolean muteClosed(Context context, Reason reason, Card card, Snapshot shown) {
        synchronized (LOCK) {
            Snapshot current = observe(context);
            if (!shown.reasons(card).contains(reason) || !current.active.contains(reason)
                    || !sameEpisode(shown, current, reason)) return false;
            return mute(context, reason, true);
        }
    }

    static boolean sameEpisode(Snapshot shown, Snapshot current, Reason reason) {
        String episode = shown.reasonEpisodes.get(reason);
        return episode != null && episode.equals(current.reasonEpisodes.get(reason));
    }

    static void resetMutes(Context context) {
        synchronized (LOCK) {
            observe(context);
            SharedPreferences prefs = prefs(context);
            JSONObject state = read(prefs);
            Set<Reason> muted = decode(state.optString("muted"), null, true);
            for (Card card : Card.values()) {
                String key = card.name() + "_dismissed";
                Set<Reason> acknowledged = decode(state.optString(key), card, false);
                acknowledged.removeAll(muted);
                put(state, key, signature(acknowledged));
            }
            put(state, "muted", "");
            save(prefs, state);
        }
    }
    static Intent reviewIntent(Context context, Reason reason) {
        Intent settings = new Intent(context, SettingsActivity.class);
        switch (reason) {
            case SYSTEM_PERMISSION: return KeepADBHomeWarnings.systemIntent(context);
            // #959: the force row and the protection level are on the Protection page.
            case FORCE_MODE: return ProtectionActivity.forceIntent(context);
            case FIXED_PORT_TEARDOWN_FAILED:
                return settings.putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true);
            case PROTECTION_ALL_WIFI: return ProtectionActivity.levelIntent(context);
            case NOTIFICATION_DETAILS: return settings.putExtra(SettingsActivity.EXTRA_FOCUS_DETAILS, true);
            case WEBHOOK_CLEARTEXT: return settings.putExtra(SettingsActivity.EXTRA_FOCUS_WEBHOOK, true);
            case PAIRING_TIMEOUT_OFF:
                return settings.putExtra(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, true);
            case RESET_KEY_STORED:
                return settings.putExtra(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, true)
                        .putExtra(SettingsNavigation.EXTRA_DESTINATION, "connection.reset_key");
            case NETWORK_IDENTITY_UNAVAILABLE:
                return KeepADBNetworkTrustPrompt.identityUnavailableFixIntent(context);
            default:
                String item = reason == Reason.NOTIFICATIONS_MISSING
                        ? KeepADBOnboarding.ITEM_NOTIFICATIONS
                        : reason == Reason.BACKGROUND_LOCATION_MISSING
                        ? KeepADBOnboarding.ITEM_BACKGROUND_LOCATION
                        : KeepADBOnboarding.ITEM_BATTERY;
                return OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS)
                        .putExtra(OnboardingActivity.EXTRA_FOCUS_ITEM, item);
        }
    }
}
