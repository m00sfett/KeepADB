package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * #1001: exports the user's settings to a file the user picks and imports them again, so a
 * reinstall does not mean setting everything up from scratch.
 *
 * <p><b>What is in the file.</b> Only the keys of {@link #RULES}: the protection level with the
 * trusted and blocked networks, the network rules, the privacy switches, the notification and
 * display options, the preselected timer duration, the profile switches (#1068) and the webhook
 * options, plus the webhook URL unless the user leaves it out.
 * Everything else is deliberately absent: the Keep-Alive switch itself (an import must never lead
 * to Wifi-ADB being turned on), the webhook main switch (an import never turns the webhook on),
 * run-time state such as force mode, a running timer and the active profile, histories,
 * diagnostics and bookkeeping, the app language
 * (Android keeps it per app) and the widgets (their IDs do not survive a reinstall). A secret such
 * as an automation token can never be exported: no rule matches it, and the export reads the rules,
 * never the whole preference file.
 *
 * <p><b>Strict import.</b> {@link #parse} checks the whole file before anything is written: the
 * format name, a supported version, the type and range of every known value and the consistency
 * of the network lists. Unknown keys are ignored (a newer app may add some); any invalid value
 * rejects the file. {@link #apply} then replaces every managed key in a single commit, so a file
 * is applied completely or not at all. The import grants no permission and changes neither
 * Wifi-ADB nor Keep-Alive.
 */
final class KeepADBSettingsBackup {
    static final String FORMAT = "keepadb-settings";
    static final int VERSION = 1;
    static final String MIME_TYPE = "application/json";
    /** Upper bound for a file the import reads; a real export is a few kilobytes. */
    static final int MAX_FILE_BYTES = 256 * 1024;
    /** #1179: reject deeply nested JSON before org.json recurses into a StackOverflowError. */
    static final int MAX_JSON_DEPTH = 8;
    /** #1179: upper bound matching the 1..9 digit ID patterns so imported IDs stay exportable. */
    static final int MAX_NEXT_ID = 999_999_999;
    private static final int MAX_STRING_LENGTH = 1024;
    private static final int MAX_SET_SIZE = 2000;

    private static final String PREFS_NAME = "keepadb_prefs";
    static final String KEY_WEBHOOK_URL = "register_webhook_url";
    private static final String KEY_WEBHOOK_ENABLED = "register_webhook_enabled";
    private static final String KEY_TRUSTED_MODE = "trusted_network_mode";
    private static final String KEY_TRUSTED_MODE_INITIALIZED = "trusted_network_mode_initialized";
    private static final String KEY_TRUSTED_IDS = "trusted_network_ids";
    private static final String KEY_TRUSTED_NEXT_ID = "trusted_network_next_id";
    private static final String KEY_SSID_IDS = "trusted_ssid_ids";
    private static final String KEY_SSID_NEXT_ID = "trusted_ssid_next_id";
    private static final String KEY_BLOCKED_BSSIDS = KeepADBNetworkBlocklist.KEY_BSSIDS;

    private static final Pattern TRUSTED_FIELD =
            Pattern.compile("trusted_network_(\\d{1,9})_(label|bssid|name|ssid|security)");
    private static final Pattern SSID_FIELD = Pattern.compile("trusted_ssid_(\\d{1,9})_ssid");
    private static final Pattern BLOCKED_FIELD =
            Pattern.compile("blocked_bssid_(?:ssid|name)_(.+)");
    private static final Pattern PROFILE_LABEL = Pattern.compile(
            "profile_[1-" + KeepADBProfiles.SLOTS + "]_" + KeepADBProfiles.FIELD_LABEL);
    private static final Pattern ID_LIST = Pattern.compile("(\\d{1,9}(,\\d{1,9})*)?");

    enum Type { BOOLEAN, INT, STRING, STRING_SET }

    /** One exported key (or key family) with its type and the values it accepts. */
    static final class Rule {
        final Pattern key;
        final Type type;
        final Set<String> allowed;

        Rule(String keyRegex, Type type, String... allowed) {
            this.key = Pattern.compile(keyRegex);
            this.type = type;
            this.allowed = allowed.length == 0 ? null
                    : Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(allowed)));
        }
    }

    /** The complete list of what the file can contain; anything else is never written or read. */
    static final List<Rule> RULES;

    static {
        List<Rule> rules = new ArrayList<>();
        for (String key : new String[]{
                "hide_notification_enabled",
                "keep_display_on_enabled",
                KeepADBPreferences.KEY_NOTIFICATION_PRIVACY_ENABLED,
                KeepADBPreferences.KEY_WIDGET_PRIVACY_ENABLED,
                KeepADBPreferences.KEY_LOCKSCREEN_PRIVACY_ENABLED,
                "privacy_mode_enabled",
                "untrusted_shutdown_enabled",
                KeepADBPreferences.KEY_OPEN_NETWORK_SHUTDOWN,
                "register_webhook_periodic_enabled",
                "trusted_network_ssid_matching",
                KeepADBTrustedNetwork.KEY_TRUST_BY_NAME,
                KeepADBTrustedNetwork.KEY_SECURITY_CHECK,
        }) {
            rules.add(new Rule(Pattern.quote(key), Type.BOOLEAN));
        }
        List<String> intervals = new ArrayList<>();
        for (KeepADBPeriodicReport.Interval interval : KeepADBPeriodicReport.Interval.values()) {
            intervals.add(interval.id);
        }
        rules.add(new Rule(Pattern.quote("register_webhook_periodic_interval"), Type.STRING,
                intervals.toArray(new String[0])));
        // #1000: the preselected timer duration; the running timer is run-time state and absent.
        List<String> durations = new ArrayList<>();
        for (KeepADBTimer.Duration duration : KeepADBTimer.Duration.values()) {
            durations.add(duration.token);
        }
        rules.add(new Rule(Pattern.quote(KeepADBPreferences.KEY_TIMER_DEFAULT_DURATION), Type.STRING,
                durations.toArray(new String[0])));
        // #1068: the profile switches (no secret in them); which one is active is run-time state.
        String slot = "profile_[1-" + KeepADBProfiles.SLOTS + "]_";
        rules.add(new Rule(slot + KeepADBProfiles.FIELD_LABEL, Type.STRING));
        List<String> choices = new ArrayList<>();
        for (KeepADBProfiles.Choice choice : KeepADBProfiles.Choice.values()) choices.add(choice.token);
        rules.add(new Rule(slot + "(" + KeepADBProfiles.FIELD_KEEP_ALIVE + "|"
                + KeepADBProfiles.FIELD_WEBHOOK + ")", Type.STRING, choices.toArray(new String[0])));
        List<String> profileTimers = new ArrayList<>(durations);
        profileTimers.add(KeepADBProfiles.NONE);
        rules.add(new Rule(slot + KeepADBProfiles.FIELD_TIMER, Type.STRING,
                profileTimers.toArray(new String[0])));
        List<String> spans = new ArrayList<>();
        for (KeepADBForceMode.Span span : KeepADBForceMode.Span.values()) spans.add(span.token);
        spans.add(KeepADBProfiles.NONE);
        rules.add(new Rule(slot + KeepADBProfiles.FIELD_FORCE, Type.STRING, spans.toArray(new String[0])));
        // #1068 b: only the option; its confirmation (FIELD_FIXED_PORT_CONFIRMED) is never exported.
        rules.add(new Rule(slot + KeepADBProfiles.FIELD_FIXED_PORT, Type.BOOLEAN));
        rules.add(new Rule(Pattern.quote(KEY_WEBHOOK_URL), Type.STRING));
        rules.add(new Rule(Pattern.quote(KEY_TRUSTED_MODE), Type.STRING,
                KeepADBTrustedNetwork.MODE_ALL_WIFI, KeepADBTrustedNetwork.MODE_ALLOWLIST));
        rules.add(new Rule(Pattern.quote(KEY_TRUSTED_IDS), Type.STRING));
        rules.add(new Rule(Pattern.quote(KEY_TRUSTED_NEXT_ID), Type.INT));
        rules.add(new Rule("trusted_network_\\d{1,9}_(label|bssid|name|ssid)", Type.STRING));
        rules.add(new Rule("trusted_network_\\d{1,9}_security", Type.INT));
        rules.add(new Rule(Pattern.quote(KEY_SSID_IDS), Type.STRING));
        rules.add(new Rule(Pattern.quote(KEY_SSID_NEXT_ID), Type.INT));
        rules.add(new Rule("trusted_ssid_\\d{1,9}_ssid", Type.STRING));
        rules.add(new Rule(Pattern.quote(KEY_BLOCKED_BSSIDS), Type.STRING_SET));
        rules.add(new Rule(Pattern.quote(KeepADBNetworkBlocklist.KEY_SSIDS), Type.STRING_SET));
        rules.add(new Rule("blocked_bssid_(ssid|name)_.+", Type.STRING));
        RULES = Collections.unmodifiableList(rules);
    }

    /** Why a file was rejected; the UI maps each to one message. */
    enum Error { NOT_A_SETTINGS_FILE, UNSUPPORTED_VERSION, INVALID_VALUE, TOO_LARGE, UNREADABLE, WRITE_FAILED }

    /** Thrown by {@link #parse}; nothing has been written when it is thrown. */
    static final class ImportException extends Exception {
        final Error error;

        ImportException(Error error, String detail) {
            super(error + ": " + detail);
            this.error = error;
        }
    }

    /** A validated file, ready for {@link #apply}. */
    static final class Snapshot {
        /** Managed key to value: Boolean, Integer, String or Set&lt;String&gt;. Sorted by key. */
        final Map<String, Object> values;

        Snapshot(Map<String, Object> values) {
            this.values = Collections.unmodifiableMap(new TreeMap<>(values));
        }

        boolean hasWebhookUrl() {
            return values.containsKey(KEY_WEBHOOK_URL);
        }

        /** #1179: true when a protection default key is absent and will keep its device value. */
        boolean omitsPreservedProtectionKeys() {
            return !values.containsKey(KeepADBPreferences.KEY_OPEN_NETWORK_SHUTDOWN)
                    || !values.containsKey(KeepADBTrustedNetwork.KEY_SECURITY_CHECK);
        }

        Snapshot withoutWebhookUrl() {
            Map<String, Object> copy = new TreeMap<>(values);
            copy.remove(KEY_WEBHOOK_URL);
            return new Snapshot(copy);
        }

        int trustedAccessPointCount() {
            return idCount((String) values.get(KEY_TRUSTED_IDS));
        }

        int blockedCount() {
            int count = 0;
            for (String key : new String[]{KEY_BLOCKED_BSSIDS, KeepADBNetworkBlocklist.KEY_SSIDS}) {
                Object set = values.get(key);
                if (set instanceof Set) count += ((Set<?>) set).size();
            }
            return count;
        }
    }

    /** What {@link #apply} did beyond writing the values, for the result message. */
    static final class ApplyResult {
        /**
         * False when the preference file could not be written to storage. The values are then in
         * effect for this process (Android applies a commit in memory first) but may be lost.
         */
        final boolean saved;
        /** The file's different webhook URL was stored; reporting stays off until the user turns it on. */
        final boolean webhookUrlChanged;
        /**
         * The file's different webhook URL was NOT applied, because synchronization is on or a
         * withdrawal at the stored URL is still outstanding; the stored webhook stays as it is.
         */
        final boolean webhookUrlKept;

        ApplyResult(boolean saved, boolean webhookUrlChanged, boolean webhookUrlKept) {
            this.saved = saved;
            this.webhookUrlChanged = webhookUrlChanged;
            this.webhookUrlKept = webhookUrlKept;
        }
    }

    private KeepADBSettingsBackup() {}

    static Rule ruleFor(String key) {
        for (Rule rule : RULES) {
            if (rule.key.matcher(key).matches()) return rule;
        }
        return null;
    }

    // --- Export ---------------------------------------------------------------------------------

    /** The file content for the current settings of {@code context}. */
    static String export(Context context, boolean includeWebhookUrl, long nowMillis,
            String appVersion) throws JSONException {
        // Run the one-time migrations first, so the file names the level and the privacy
        // switches explicitly instead of relying on defaults.
        return export(currentSettings(context), includeWebhookUrl, nowMillis, appVersion);
    }

    /** The stored preferences after the one-time migrations, as export and import preview read them. */
    static Map<String, ?> currentSettings(Context context) {
        KeepADBTrustedNetwork.getMode(context);
        KeepADBPreferences.isNotificationPrivacyEnabled(context);
        return prefs(context).getAll();
    }

    /** Pure form of {@link #export(Context, boolean, long, String)} over a preference snapshot. */
    static String export(Map<String, ?> stored, boolean includeWebhookUrl, long nowMillis,
            String appVersion) throws JSONException {
        JSONObject settings = new JSONObject();
        Map<String, Object> managed = new TreeMap<>();
        for (Map.Entry<String, ?> entry : stored.entrySet()) {
            if (ruleFor(entry.getKey()) != null) managed.put(entry.getKey(), entry.getValue());
        }
        dropOrphans(managed);
        for (Map.Entry<String, ?> entry : managed.entrySet()) {
            String key = entry.getKey();
            if (!includeWebhookUrl && KEY_WEBHOOK_URL.equals(key)) continue;
            Rule rule = ruleFor(key);
            if (rule == null) continue;
            Object value = entry.getValue();
            if (!hasType(value, rule.type)) continue;
            if (KEY_WEBHOOK_URL.equals(key)
                    && !WebhookUrlCodec.isValid((String) value)) {
                continue;
            }
            if (value instanceof Set) {
                List<String> sorted = new ArrayList<>();
                for (Object element : (Set<?>) value) sorted.add(String.valueOf(element));
                Collections.sort(sorted);
                settings.put(key, new JSONArray(sorted));
            } else {
                settings.put(key, value);
            }
        }
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("exportedAt", nowMillis);
        if (appVersion != null) root.put("appVersion", appVersion);
        root.put("settings", settings);
        String content = root.toString(2);
        try {
            parse(content); // Self-check: never hand the user a file the import would reject.
        } catch (ImportException e) {
            throw new JSONException("export failed its own validation: " + e.getMessage());
        }
        return content;
    }

    /**
     * Drops name fields that belong to no listed entry. An older app version could lift a block or
     * drop an entry without knowing every field, so such leftovers can exist; they mean nothing to
     * the app and would make the strict import reject the file.
     */
    private static void dropOrphans(Map<String, Object> managed) {
        Set<Integer> trusted = ids(stringOrNull(managed.get(KEY_TRUSTED_IDS)));
        Set<Integer> ssids = ids(stringOrNull(managed.get(KEY_SSID_IDS)));
        Object blockedValue = managed.get(KEY_BLOCKED_BSSIDS);
        Set<?> blocked = blockedValue instanceof Set ? (Set<?>) blockedValue : Collections.emptySet();
        Iterator<String> keys = managed.keySet().iterator();
        while (keys.hasNext()) {
            String key = keys.next();
            Matcher trustedField = TRUSTED_FIELD.matcher(key);
            Matcher ssidField = SSID_FIELD.matcher(key);
            Matcher blockedField = BLOCKED_FIELD.matcher(key);
            if ((trustedField.matches() && !trusted.contains(Integer.valueOf(trustedField.group(1))))
                    || (ssidField.matches() && !ssids.contains(Integer.valueOf(ssidField.group(1))))
                    || (blockedField.matches() && !blocked.contains(blockedField.group(1)))) {
                keys.remove();
            }
        }
    }

    private static String stringOrNull(Object value) {
        return value instanceof String && ID_LIST.matcher((String) value).matches()
                ? (String) value : null;
    }

    private static boolean hasType(Object value, Type type) {
        switch (type) {
            case BOOLEAN: return value instanceof Boolean;
            case INT: return value instanceof Integer;
            case STRING: return value instanceof String;
            case STRING_SET: return value instanceof Set;
            default: return false;
        }
    }

    // --- Import ---------------------------------------------------------------------------------

    /** Validates a whole file; throws without side effects if anything is wrong. */
    static Snapshot parse(String content) throws ImportException {
        if (content == null) throw new ImportException(Error.UNREADABLE, "no content");
        if (content.length() > MAX_FILE_BYTES) throw new ImportException(Error.TOO_LARGE, "size");
        if (exceedsJsonDepth(content, MAX_JSON_DEPTH)) {
            throw new ImportException(Error.NOT_A_SETTINGS_FILE, "nesting");
        }
        JSONObject root;
        try {
            root = new JSONObject(content);
        } catch (JSONException | RuntimeException | StackOverflowError e) {
            throw new ImportException(Error.NOT_A_SETTINGS_FILE, "not JSON");
        }
        if (!FORMAT.equals(root.opt("format"))) {
            throw new ImportException(Error.NOT_A_SETTINGS_FILE, "format");
        }
        Object version = root.opt("version");
        if (!(version instanceof Integer)) {
            throw new ImportException(Error.NOT_A_SETTINGS_FILE, "version");
        }
        if ((Integer) version != VERSION) {
            throw new ImportException(Error.UNSUPPORTED_VERSION, String.valueOf(version));
        }
        Object settingsValue = root.opt("settings");
        if (!(settingsValue instanceof JSONObject)) {
            throw new ImportException(Error.NOT_A_SETTINGS_FILE, "settings");
        }
        JSONObject settings = (JSONObject) settingsValue;
        Map<String, Object> values = new LinkedHashMap<>();
        Iterator<String> keys = settings.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Rule rule = ruleFor(key);
            if (rule == null) continue; // Unknown keys are ignored, e.g. from a newer version.
            values.put(key, convert(key, rule, settings.opt(key)));
        }
        checkConsistency(values);
        return new Snapshot(values);
    }

    private static Object convert(String key, Rule rule, Object raw) throws ImportException {
        switch (rule.type) {
            case BOOLEAN:
                if (raw instanceof Boolean) return raw;
                break;
            case INT:
                if (raw instanceof Integer && (Integer) raw >= 0) return raw;
                break;
            case STRING:
                if (raw instanceof String && isAcceptableString(key, rule, (String) raw)) {
                    if (KEY_WEBHOOK_URL.equals(key)) {
                        return WebhookUrlCodec.sanitize((String) raw).trim();
                    }
                    return raw;
                }
                break;
            case STRING_SET:
                if (raw instanceof JSONArray) return convertSet(key, (JSONArray) raw);
                break;
            default:
                break;
        }
        throw new ImportException(Error.INVALID_VALUE, key);
    }

    private static boolean isAcceptableString(String key, Rule rule, String value) {
        // Control characters are fine in a network name the app itself accepted (JSON escapes
        // them); the fixed values, the URL and the ID lists exclude them by their own rules.
        if (value.length() > MAX_STRING_LENGTH) return false;
        if (rule.allowed != null) return rule.allowed.contains(value);
        if (KEY_WEBHOOK_URL.equals(key)) {
            if (!WebhookUrlCodec.isValid(value)) return false;
            String sanitized = WebhookUrlCodec.sanitize(value);
            return sanitized != null && WebhookUrlCodec.isValid(sanitized);
        }
        if (KEY_TRUSTED_IDS.equals(key) || KEY_SSID_IDS.equals(key)) {
            return ID_LIST.matcher(value).matches();
        }
        if (PROFILE_LABEL.matcher(key).matches()) {
            // #1068: the rule of the profile screen; a name it would not save is rejected.
            return value.equals(KeepADBProfiles.normalizeLabel(value));
        }
        return !value.isEmpty();
    }

    private static Set<String> convertSet(String key, JSONArray array) throws ImportException {
        if (array.length() > MAX_SET_SIZE) throw new ImportException(Error.INVALID_VALUE, key);
        Set<String> set = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            Object element = array.opt(i);
            if (!(element instanceof String)) throw new ImportException(Error.INVALID_VALUE, key);
            String value = (String) element;
            if (value.isEmpty() || value.length() > MAX_STRING_LENGTH) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
            // The blocklist stores and looks up its canonical forms only; any other form would be
            // accepted here and then never match.
            if (KEY_BLOCKED_BSSIDS.equals(key)
                    && !value.equals(KeepADBNetworkBlocklist.normalizeBssid(value))) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
            if (KeepADBNetworkBlocklist.KEY_SSIDS.equals(key)
                    && !KeepADBNetworkBlocklist.isUsableSsid(value)) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
            set.add(value);
        }
        return set;
    }

    /**
     * The network lists must hang together the way the app writes them: every listed entry has its
     * address (or name), no field belongs to an unlisted entry, and the next free ID is above every
     * listed one. A file that breaks this was edited or damaged and is rejected as a whole.
     */
    private static void checkConsistency(Map<String, Object> values) throws ImportException {
        Set<Integer> trusted = ids((String) values.get(KEY_TRUSTED_IDS));
        Set<Integer> ssids = ids((String) values.get(KEY_SSID_IDS));
        Object blockedValue = values.get(KEY_BLOCKED_BSSIDS);
        Set<?> blocked = blockedValue instanceof Set ? (Set<?>) blockedValue : Collections.emptySet();
        for (String key : values.keySet()) {
            Matcher trustedField = TRUSTED_FIELD.matcher(key);
            if (trustedField.matches() && !trusted.contains(Integer.valueOf(trustedField.group(1)))) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
            Matcher ssidField = SSID_FIELD.matcher(key);
            if (ssidField.matches() && !ssids.contains(Integer.valueOf(ssidField.group(1)))) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
            Matcher blockedField = BLOCKED_FIELD.matcher(key);
            if (blockedField.matches() && !blocked.contains(blockedField.group(1))) {
                throw new ImportException(Error.INVALID_VALUE, key);
            }
        }
        for (Integer id : trusted) {
            if (!values.containsKey("trusted_network_" + id + "_bssid")) {
                throw new ImportException(Error.INVALID_VALUE, KEY_TRUSTED_IDS);
            }
        }
        for (Integer id : ssids) {
            if (!values.containsKey("trusted_ssid_" + id + "_ssid")) {
                throw new ImportException(Error.INVALID_VALUE, KEY_SSID_IDS);
            }
        }
        checkNextId(values, KEY_TRUSTED_NEXT_ID, trusted);
        checkNextId(values, KEY_SSID_NEXT_ID, ssids);
    }

    private static boolean exceedsJsonDepth(String content, int maxDepth) {
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
                if (depth > maxDepth) return true;
            } else if (c == '}' || c == ']') {
                if (depth > 0) depth--;
            }
        }
        return false;
    }

    private static void checkNextId(Map<String, Object> values, String key, Set<Integer> ids)
            throws ImportException {
        Object next = values.get(key);
        if (next instanceof Integer && ((Integer) next < 1 || (Integer) next > MAX_NEXT_ID)) {
            throw new ImportException(Error.INVALID_VALUE, key);
        }
        if (ids.isEmpty()) return;
        if (!(next instanceof Integer) || (Integer) next <= Collections.max(ids)) {
            throw new ImportException(Error.INVALID_VALUE, key);
        }
    }

    /** In stored order: at runtime the first entry of an access point listed twice counts (#1209). */
    private static Set<Integer> ids(String list) {
        Set<Integer> ids = new java.util.LinkedHashSet<>();
        if (list == null || list.isEmpty()) return ids;
        for (String part : list.split(",")) ids.add(Integer.valueOf(part));
        return ids;
    }

    private static int idCount(String list) {
        return ids(list).size();
    }

    /**
     * Replaces the managed settings with {@code snapshot} in one commit. A key the file does not
     * name returns to its default, with three exceptions: without a webhook URL in the file the
     * stored URL and its on/off state stay as they are; a different webhook URL is kept off while
     * sync or a withdrawal is active (below); and omitted protection-default keys
     * ({@code open_network_shutdown_enabled}, {@code trusted_network_security_check}) keep their
     * current stored values on the device (#1179).
     *
     * <p>A different URL replaces the stored one only while nothing may be registered at the stored
     * one: synchronization off and no withdrawal outstanding ({@link
     * KeepADBRegisterClient#hasOutstandingWithdrawal}). Then synchronization stays off until the
     * user turns it on. Otherwise the file's URL is left out and the stored webhook stays as it is,
     * so the withdrawal and retry rules of the webhook settings keep owning a URL change; the user
     * changes it there. After a reinstall nothing is stored, so the file's URL applies.
     */
    static ApplyResult apply(Context context, Snapshot snapshot) {
        SharedPreferences prefs = prefs(context);
        boolean urlChanged = webhookUrlChanges(prefs, snapshot);
        boolean keepUrl = urlChanged && (prefs.getBoolean(KEY_WEBHOOK_ENABLED, false)
                || KeepADBRegisterClient.hasOutstandingWithdrawal(context));
        Snapshot effective = keepUrl ? snapshot.withoutWebhookUrl() : snapshot;
        boolean saved = commit(prefs, effective);
        return new ApplyResult(saved, urlChanged && !keepUrl, keepUrl);
    }

    private static boolean webhookUrlChanges(SharedPreferences prefs, Snapshot snapshot) {
        return snapshot.hasWebhookUrl()
                && !snapshot.values.get(KEY_WEBHOOK_URL).equals(prefs.getString(KEY_WEBHOOK_URL, null));
    }

    private static boolean isPreservedWhenOmitted(String key) {
        return KeepADBPreferences.KEY_OPEN_NETWORK_SHUTDOWN.equals(key)
                || KeepADBTrustedNetwork.KEY_SECURITY_CHECK.equals(key);
    }

    /** Whether {@link #commit} drops the stored value of {@code key} before writing the file's. */
    private static boolean isReplaced(String key, Snapshot snapshot) {
        if (ruleFor(key) == null) return false;
        if (KEY_WEBHOOK_URL.equals(key) && !snapshot.hasWebhookUrl()) return false;
        return !(isPreservedWhenOmitted(key) && !snapshot.values.containsKey(key));
    }

    /** The single write of {@link #apply}, separate so tests can run it on a plain preference file. */
    static boolean commit(SharedPreferences prefs, Snapshot snapshot) {
        boolean urlChanged = webhookUrlChanges(prefs, snapshot);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (isReplaced(key, snapshot)) editor.remove(key);
        }
        for (Map.Entry<String, Object> entry : snapshot.values.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Boolean) {
                editor.putBoolean(entry.getKey(), (Boolean) value);
            } else if (value instanceof Integer) {
                editor.putInt(entry.getKey(), (Integer) value);
            } else if (value instanceof Set) {
                @SuppressWarnings("unchecked")
                Set<String> set = (Set<String>) value;
                editor.putStringSet(entry.getKey(), new HashSet<>(set));
            } else {
                editor.putString(entry.getKey(), (String) value);
            }
        }
        // #1068: the profile definitions were replaced, so none of them was activated as it reads now.
        editor.remove(KeepADBProfiles.KEY_ACTIVE);
        // #1068 b: an import never restores a fixed-port confirmation, also not one per profile.
        for (int slot = 1; slot <= KeepADBProfiles.SLOTS; slot++) {
            editor.remove(KeepADBProfiles.key(slot, KeepADBProfiles.FIELD_FIXED_PORT_CONFIRMED));
        }
        // ...nor one given in an open profile screen and not saved yet (#1068 b review).
        editor.putInt(KeepADBProfiles.KEY_CONSENT_GENERATION,
                prefs.getInt(KeepADBProfiles.KEY_CONSENT_GENERATION, 0) + 1);
        // A new destination never starts reporting on its own; the user switches it on.
        if (urlChanged) editor.putBoolean(KEY_WEBHOOK_ENABLED, false);
        // The imported values are explicit choices: keep the one-time migrations from rewriting them.
        if (snapshot.values.containsKey(KEY_TRUSTED_MODE)) {
            editor.putBoolean(KEY_TRUSTED_MODE_INITIALIZED, true);
        }
        editor.putBoolean(KeepADBPreferences.KEY_PRIVACY_SPLIT_INITIALIZED, true);
        return editor.commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // --- #1206: what an import does to the protection -------------------------------------------

    /** The switches that only ever turn Wifi-ADB off or pause turning it on. */
    static final String[] PROTECTION_SWITCHES = {
            "untrusted_shutdown_enabled",
            KeepADBPreferences.KEY_OPEN_NETWORK_SHUTDOWN,
            KeepADBTrustedNetwork.KEY_SECURITY_CHECK,
    };

    /** The managed preferences as {@link #commit} leaves them; the webhook URL rules aside. */
    static Map<String, Object> afterImport(Map<String, ?> stored, Snapshot snapshot) {
        Map<String, Object> after = new HashMap<>(stored);
        for (String key : stored.keySet()) {
            if (isReplaced(key, snapshot)) after.remove(key);
        }
        after.putAll(snapshot.values);
        return after;
    }

    /** {@link KeepADBTrustedNetwork#getProtectionLevel} over a preference map. */
    static KeepADBTrustedNetwork.ProtectionLevel protectionLevel(Map<String, ?> prefs) {
        if (KeepADBTrustedNetwork.MODE_ALL_WIFI.equals(prefs.get(KEY_TRUSTED_MODE))) {
            return KeepADBTrustedNetwork.ProtectionLevel.LEGACY_ALL_WIFI;
        }
        if (Boolean.TRUE.equals(prefs.get("trusted_network_ssid_matching"))
                && !ids(stringOrNull(prefs.get(KEY_SSID_IDS))).isEmpty()) {
            return KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST;
        }
        if (Boolean.TRUE.equals(prefs.get(KeepADBTrustedNetwork.KEY_TRUST_BY_NAME))) {
            return KeepADBTrustedNetwork.ProtectionLevel.BALANCED;
        }
        return KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY;
    }

    /**
     * True when {@code after} trusts a network {@code before} does not (wider level, a new access
     * point or name, a lifted block, a lower security baseline) or turns a protection switch off.
     */
    static boolean weakensProtection(Map<String, ?> before, Map<String, ?> after) {
        // #1209: Maximum security to Balanced widens the policy even while the allowlist is empty
        // and no derived name shows up in the grants below. Other preset pairs are compared by
        // their grants (the legacy name list can be narrower than Balanced).
        if (protectionLevel(before) == KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY
                && protectionLevel(after) == KeepADBTrustedNetwork.ProtectionLevel.BALANCED) {
            return true;
        }
        for (String key : PROTECTION_SWITCHES) {
            if (Boolean.TRUE.equals(before.get(key)) && !Boolean.TRUE.equals(after.get(key))) {
                return true;
            }
        }
        Set<String> granted = grants(before);
        if (!granted.contains("*") && !granted.containsAll(grants(after))) return true;
        // A lower or missing security baseline lets a weaker twin of a trusted access point pass.
        Map<String, Integer> was = baselines(before);
        for (Map.Entry<String, Integer> entry : baselines(after).entrySet()) {
            Integer previous = was.get(entry.getKey());
            if (previous != null && entry.getValue() < previous) return true;
        }
        return !blocked(after).containsAll(blocked(before));
    }

    /**
     * #1209: how many access points the allowlist names more than once. Only the security baseline
     * of the first entry counts while Keep-Alive runs, and the import preview compares that one;
     * the names of all entries still count for trust by name.
     */
    static int duplicateAccessPoints(Map<String, ?> prefs) {
        Set<String> seen = new HashSet<>();
        Set<String> twice = new HashSet<>();
        for (Integer id : ids(stringOrNull(prefs.get(KEY_TRUSTED_IDS)))) {
            Object bssid = prefs.get("trusted_network_" + id + "_bssid");
            if (!(bssid instanceof String)) continue;
            String key = ((String) bssid).toLowerCase(java.util.Locale.ROOT);
            if (!seen.add(key)) twice.add(key);
        }
        return twice.size();
    }

    /** Trusted address to the security tier of its first entry, 0 (unknown) without one. */
    private static Map<String, Integer> baselines(Map<String, ?> prefs) {
        Map<String, Integer> baselines = new HashMap<>();
        for (Integer id : ids(stringOrNull(prefs.get(KEY_TRUSTED_IDS)))) {
            Object bssid = prefs.get("trusted_network_" + id + "_bssid");
            Object tier = prefs.get("trusted_network_" + id + "_security");
            if (!(bssid instanceof String)) continue;
            baselines.putIfAbsent(((String) bssid).toLowerCase(java.util.Locale.ROOT),
                    tier instanceof Integer ? (Integer) tier : KeepADBNetworkSecurity.TIER_UNKNOWN);
        }
        return baselines;
    }

    /** What the policy trusts: "*" for every unblocked network, else access points and names. */
    private static Set<String> grants(Map<String, ?> prefs) {
        Set<String> grants = new HashSet<>();
        if (KeepADBTrustedNetwork.MODE_ALL_WIFI.equals(prefs.get(KEY_TRUSTED_MODE))) {
            grants.add("*");
            return grants;
        }
        boolean byName = Boolean.TRUE.equals(prefs.get(KeepADBTrustedNetwork.KEY_TRUST_BY_NAME));
        for (Integer id : ids(stringOrNull(prefs.get(KEY_TRUSTED_IDS)))) {
            Object bssid = prefs.get("trusted_network_" + id + "_bssid");
            if (!(bssid instanceof String)) continue;
            grants.add("bssid:" + ((String) bssid).toLowerCase(java.util.Locale.ROOT));
            if (byName) {
                Object label = prefs.get("trusted_network_" + id + "_label");
                String name = KeepADBTrustedNetwork.ssidFromLabel(
                        label instanceof String ? (String) label : (String) bssid, (String) bssid);
                if (name != null) grants.add("name:" + name);
            }
        }
        if (Boolean.TRUE.equals(prefs.get("trusted_network_ssid_matching"))) {
            for (Integer id : ids(stringOrNull(prefs.get(KEY_SSID_IDS)))) {
                Object name = prefs.get("trusted_ssid_" + id + "_ssid");
                if (name instanceof String) grants.add("name:" + name);
            }
        }
        return grants;
    }

    private static Set<String> blocked(Map<String, ?> prefs) {
        Set<String> blocked = new HashSet<>();
        for (String key : new String[]{KEY_BLOCKED_BSSIDS, KeepADBNetworkBlocklist.KEY_SSIDS}) {
            Object set = prefs.get(key);
            if (!(set instanceof Set)) continue;
            for (Object value : (Set<?>) set) blocked.add(key + ":" + value);
        }
        return blocked;
    }

    /** The host (and port) of the file's webhook URL, without path or query; null without one. */
    static String webhookHost(Snapshot snapshot) {
        Object url = snapshot.values.get(KEY_WEBHOOK_URL);
        if (!(url instanceof String)) return null;
        try {
            java.net.URI uri = new java.net.URI((String) url);
            String host = uri.getHost();
            if (host == null) return null;
            if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
            return uri.getPort() == -1 ? host : host + ":" + uri.getPort();
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }
}
