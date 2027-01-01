package de.hohnepeople.keepadb;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * #1467 (E-6): the answers of a setup that was not applied yet. They are stored on every change,
 * so leaving keeps them; only {@link SetupPlan#apply} turns them into settings.
 */
final class SetupDraft {
    enum Paired { YES, NO, UNSURE }

    final SetupGoal goal;
    SetupPage page = SetupPage.START;
    Paired paired;
    SetupGoal.Session session;
    KeepADBTimer.Duration duration;
    /** How recovery recognizes a trusted Wi-Fi; only the two offered levels. */
    KeepADBTrustedNetwork.ProtectionLevel level;
    SetupGoal.Integration integration;
    /** E-5: the answer for exactly the access point it was given for. */
    Boolean trust;
    String trustBssid;
    String trustLabel;
    Integer trustTier;
    /** The IDs of the proposed changes the user switched off. */
    final Set<String> excluded = new LinkedHashSet<>();
    /** What the permissions page asked for; a row stays there after it was granted. */
    final Set<String> asked = new LinkedHashSet<>();

    private SetupDraft(SetupGoal goal) {
        this.goal = goal;
    }

    /** The answers a purpose starts with: its defaults and, where they fit, the stored settings. */
    static SetupDraft start(Context context, SetupGoal goal) {
        SetupDraft draft = new SetupDraft(goal);
        draft.session = goal.defaultSession;
        // E-7: what already runs stays the proposal; the preview then has nothing to change.
        if (goal.asksSession && KeepADBPreferences.isKeepAliveEnabled(context)) {
            draft.session = SetupGoal.Session.RECOVERY;
        }
        draft.duration = KeepADBPreferences.getTimerDefaultDuration(context);
        KeepADBTrustedNetwork.ProtectionLevel stored = KeepADBTrustedNetwork.getProtectionLevel(context);
        if (stored == KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY
                || stored == KeepADBTrustedNetwork.ProtectionLevel.BALANCED) {
            draft.level = stored;
        }
        return draft;
    }

    /** The permissions the purpose needs and Android has not given (E-2). */
    List<String> missing(Context context) {
        List<String> missing = new ArrayList<>();
        if (session == null) return missing;
        for (String item : session.permissions) {
            if (!OnboardingPermissions.isGranted(context, item)) missing.add(item);
        }
        return missing;
    }

    /** The rows of the permissions page: what is missing, and what was when it was opened. */
    Set<String> permissions(Context context) {
        Set<String> rows = new LinkedHashSet<>(missing(context));
        if (page == SetupPage.PERMISSIONS) rows.addAll(asked);
        return rows;
    }

    void answerTrust(KeepADBNetworkIdentity identity, boolean wanted) {
        trust = wanted;
        trustBssid = identity.bssid;
        trustLabel = KeepADBNetworkTrustPrompt.labelFor(identity);
        trustTier = identity.securityTier;
    }

    void clearTrustAnswer() {
        trust = null;
        trustBssid = null;
        trustLabel = null;
        trustTier = null;
    }

    static boolean canConfirmTrust(Context context, KeepADBNetworkIdentity identity) {
        return identity.isKnown() && (!KeepADBNetworkSecurity.isSupported()
                || !KeepADBTrustedNetwork.isSecurityCheckEnabled(context)
                || identity.securityTier != null && identity.securityTier != KeepADBNetworkSecurity.TIER_UNKNOWN);
    }

    boolean hasTrustAnswer(KeepADBNetworkIdentity identity) {
        return trust != null && identity.isKnown() && identity.bssid.equalsIgnoreCase(trustBssid)
                && (!trust || Objects.equals(trustTier, identity.securityTier));
    }

    /** E-1: the shortcuts to propose. Before the first pairing they are about getting there. */
    List<HomeShortcut> shortcuts(Context context) {
        List<HomeShortcut> wanted = new ArrayList<>(goal.asksPaired && paired != Paired.YES
                && !SetupShortcutOffer.pairingOfferResolved(context)
                ? List.of(HomeShortcut.TIMER, HomeShortcut.PROTECTION, HomeShortcut.PAIR_PC)
                : goal.shortcuts(integration));
        wanted.retainAll(HomeShortcuts.offered(context));
        return wanted;
    }

    // ---- Storage ----------------------------------------------------------------------------------

    static SetupDraft load(Context context) {
        return decode(KeepADBPreferences.getSetupDraft(context));
    }

    void save(Context context) {
        KeepADBPreferences.setSetupDraft(context, encode());
    }

    static void discard(Context context) {
        KeepADBPreferences.setSetupDraft(context, null);
    }

    String encode() {
        try {
            return new JSONObject()
                    .put("goal", goal.name())
                    .put("page", page.name())
                    .putOpt("paired", name(paired))
                    .putOpt("session", name(session))
                    .putOpt("duration", duration == null ? null : duration.token)
                    .putOpt("level", name(level))
                    .putOpt("integration", name(integration))
                    .putOpt("trust", trust)
                    .putOpt("trust_bssid", trustBssid)
                    .putOpt("trust_label", trustLabel)
                    .putOpt("trust_tier", trustTier)
                    .put("excluded", new JSONArray(excluded))
                    .put("asked", new JSONArray(asked))
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only for non-finite numbers
        }
    }

    /** Null for nothing, damaged data and a purpose this version does not know. */
    static SetupDraft decode(String raw) {
        if (raw == null) return null;
        try {
            JSONObject json = new JSONObject(raw);
            SetupGoal goal = value(SetupGoal.class, json, "goal");
            if (goal == null) return null;
            SetupDraft draft = new SetupDraft(goal);
            SetupPage page = value(SetupPage.class, json, "page");
            if (page != null) draft.page = page;
            draft.paired = value(Paired.class, json, "paired");
            draft.session = value(SetupGoal.Session.class, json, "session");
            draft.duration = KeepADBTimer.Duration.fromToken(json.optString("duration"));
            draft.level = value(KeepADBTrustedNetwork.ProtectionLevel.class, json, "level");
            draft.integration = value(SetupGoal.Integration.class, json, "integration");
            if (json.has("trust") && json.has("trust_bssid")) {
                draft.trust = json.getBoolean("trust");
                draft.trustBssid = json.getString("trust_bssid");
                draft.trustLabel = json.optString("trust_label");
                if (json.has("trust_tier")) draft.trustTier = json.getInt("trust_tier");
            }
            addAll(draft.excluded, json.optJSONArray("excluded"));
            addAll(draft.asked, json.optJSONArray("asked"));
            return draft;
        } catch (JSONException e) {
            return null;
        }
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static <T extends Enum<T>> T value(Class<T> type, JSONObject json, String key) {
        String name = json.optString(key);
        for (T value : type.getEnumConstants()) {
            if (value.name().equals(name)) return value;
        }
        return null;
    }

    private static void addAll(Set<String> target, JSONArray values) {
        for (int i = 0; values != null && i < values.length(); i++) target.add(values.optString(i));
    }
}
