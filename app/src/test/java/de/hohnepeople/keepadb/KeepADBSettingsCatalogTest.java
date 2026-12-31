package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import de.hohnepeople.keepadb.catalog.Catalog;

/** #1441, AK-01: every shipped function has one place, one exact destination and can be found. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBSettingsCatalogTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    private static final Catalog CATALOG = KeepADBSettingsCatalog.CATALOG;

    /** The approved table of the UI specification, section 5. IDs may be stored, so they stay. */
    private static final Map<String, List<String>> TOPICS = new LinkedHashMap<>();
    static {
        TOPICS.put("connection", List.of("grant", "keep_grants", "reset_key", "pair_computer",
                "pairing_expiry", "developer_options", "fixed_port", "fixed_port_number",
                "fixed_port_pair", "fixed_port_activate", "fixed_port_delete"));
        TOPICS.put("keep_alive", List.of("switch", "force", "battery"));
        TOPICS.put("protection", List.of("current_network", "level", "networks", "location",
                "background", "untrusted_shutdown", "open_network_shutdown", "security_check"));
        TOPICS.put("timer", List.of("start", "extend", "remove", "default_duration"));
        TOPICS.put("profiles", List.of("configure", "tile", "fixed_port"));
        TOPICS.put("automation", List.of("access", "token", "new_token", "guide"));
        TOPICS.put("webhook", List.of("switch", "url", "copy_url", "copy_endpoint", "periodic",
                "history", "vpn_battery", "vpn_settings"));
        TOPICS.put("home", List.of("setup_assistant"));
        TOPICS.put("notifications", List.of("persistent", "permission"));
        TOPICS.put("privacy", List.of("app", "notifications", "lockscreen", "widgets"));
        TOPICS.put("appearance", List.of("language", "keep_display_on"));
        TOPICS.put("diagnostics", List.of("export", "muted_warnings", "backup_export",
                "backup_import", "reset"));
        TOPICS.put("help", List.of("report_problem", "feedback", "about"));
    }

    private Application app;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
    }

    private static List<Catalog.Topic> topics() {
        return CATALOG.groups.stream().flatMap(g -> g.topics.stream()).collect(Collectors.toList());
    }

    private static List<Catalog.Entry> entries() {
        return topics().stream().flatMap(t -> t.entries.stream()).collect(Collectors.toList());
    }

    private List<String> search(Context context, String query) {
        return CATALOG.search(context, query).stream().map(e -> e.id).collect(Collectors.toList());
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    /** Every prerequisite met and the conditional controls present. */
    private void configureEverything() {
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        Settings.Global.putLong(app.getContentResolver(), KeepADBPairingTimeout.SETTING, 604800000L);
        prefs().edit()
                .putBoolean("keep_alive_enabled", true)
                .putBoolean("automation_enabled", true)
                .putString("register_webhook_url", "https://secret-host.example/secret-path")
                .putBoolean("register_webhook_enabled", true)
                .putString("register_webhook_last_endpoint", "192.168.77.12:41234")
                .putBoolean("fixed_port_enabled", true)
                .putBoolean("fixed_port_paired", true)
                .putString("reset_key_fingerprint", "9C:4E:77")
                .commit();
    }

    // Mapping

    @Test
    public void threeGroupsHoldTheThirteenTopicsInTheApprovedOrder() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (Catalog.Group group : CATALOG.groups) {
            groups.put(group.id, group.topics.stream().map(t -> t.id).collect(Collectors.toList()));
        }
        assertEquals(Map.of(
                "connection_protection", List.of("connection", "keep_alive", "protection"),
                "automation_integrations", List.of("timer", "profiles", "automation", "webhook"),
                "app_help", List.of("home", "notifications", "privacy", "appearance",
                        "diagnostics", "help")), groups);
        assertEquals(List.of("connection_protection", "automation_integrations", "app_help"),
                new ArrayList<>(groups.keySet()));
    }

    @Test
    public void everyTopicHoldsItsShippedFunctions() {
        Map<String, List<String>> actual = new LinkedHashMap<>();
        for (Catalog.Topic topic : topics()) {
            actual.put(topic.id, topic.entries.stream()
                    .map(e -> e.id.substring(topic.id.length() + 1)).collect(Collectors.toList()));
        }
        assertEquals(TOPICS, actual);
    }

    // Destinations

    /**
     * Opens each destination for real. With the prerequisites met, its control must exist and be
     * visible, so an ID that points to the wrong page or into a closed card fails here.
     */
    @Test
    public void everyDestinationShowsItsControl() {
        configureEverything();
        // These controls only exist in a state that excludes the one above.
        Set<String> otherState = Set.of("timer.extend", "timer.remove",
                "connection.fixed_port_pair");
        // shortcut: 1.18.0 has no link that opens the backup card, so only the control itself is
        // checked; drop this once the topic pages open entries by ID.
        Set<String> closedCard = Set.of("diagnostics.backup_export", "diagnostics.backup_import");
        List<String> wrong = new ArrayList<>();
        assertFalse(entries().isEmpty());
        for (Catalog.Entry entry : entries()) {
            Intent intent = entry.page.intent(app);
            assertNotNull(entry.id, app.getPackageManager().resolveActivity(intent, 0));
            if (entry.anchorId == 0) {
                assertNotNull(entry.id + " names no target",
                        intent.getStringExtra(OnboardingActivity.EXTRA_FOCUS_ITEM));
                continue;
            }
            ActivityController<? extends Activity> controller =
                    Robolectric.buildActivity(activityClass(intent), intent).setup();
            View anchor = controller.get().findViewById(entry.anchorId);
            if (anchor == null) {
                wrong.add(entry.id + ": missing");
            } else if (!otherState.contains(entry.id) && !closedCard.contains(entry.id)
                    && !anchor.isShown()) {
                wrong.add(entry.id + ": not visible");
            }
            controller.pause().stop().destroy();
        }
        assertEquals(List.of(), wrong);
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Activity> activityClass(Intent intent) {
        try {
            return (Class<? extends Activity>) Class.forName(intent.getComponent().getClassName());
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    /** P-2: looking something up must not write anything, not even with everything configured. */
    @Test
    public void searchingAndResolvingChangesNoSetting() {
        configureEverything();
        Map<String, ?> before = new HashMap<>(prefs().getAll());
        int wifiAdb = Settings.Global.getInt(app.getContentResolver(), "adb_wifi_enabled", -1);
        assertFalse(CATALOG.search(app, "wifi").isEmpty());
        for (Catalog.Entry entry : entries()) {
            entry.isAvailable(app);
            CATALOG.unmetPrerequisite(app, entry);
            entry.page.intent(app);
        }
        assertEquals(before, prefs().getAll());
        assertEquals(wifiAdb,
                Settings.Global.getInt(app.getContentResolver(), "adb_wifi_enabled", -1));
        assertNull("nothing was opened", shadowOf(app).getNextStartedActivity());
    }

    // Completeness

    /** Controls that belong to a neighbouring entry instead of having one of their own. */
    private static final Map<String, String> PART_OF = new HashMap<>();
    static {
        for (String id : new String[]{"token_reveal", "token_copy"}) {
            PART_OF.put("settings_automation_" + id, "automation.token");
        }
        for (String id : new String[]{"url_show", "clear", "save"}) {
            PART_OF.put("settings_webhook_" + id, "webhook.url");
        }
        for (String id : new String[]{"activate", "end", "change"}) {
            PART_OF.put("settings_force_" + id, "keep_alive.force");
        }
        for (String id : new String[]{"15m", "30m", "1h", "4h", "12h", "24h"}) {
            PART_OF.put("settings_webhook_periodic_" + id, "webhook.periodic");
        }
        // The hints open and close their own long text.
        PART_OF.put("protection_untrusted_shutdown_hint", "protection.untrusted_shutdown");
        PART_OF.put("protection_open_network_shutdown_hint", "protection.open_network_shutdown");
        PART_OF.put("settings_security_check_hint", "protection.security_check");
        PART_OF.put("settings_background_location_status", "protection.background");
        PART_OF.put("choice_card", "protection.level");
        PART_OF.put("settings_webhook_history", "webhook.history");
        PART_OF.put("settings_muted_warnings", "diagnostics.muted_warnings");
        PART_OF.put("settings_reset_key_delete", "connection.reset_key");
        PART_OF.put("settings_website_link", "help.about");
        PART_OF.put("settings_protection_row", "protection.level");
        PART_OF.put("network_status_action", "protection.current_network");
        PART_OF.put("network_status_decide", "protection.current_network");
        PART_OF.put("network_networks_row", "protection.networks");
        PART_OF.put("settings_background_location_button", "protection.background");
    }

    /** P-5: no control of the shipped settings pages is left without a place in the catalog. */
    @Test
    public void everyControlOfTheShippedSettingsPagesHasAnEntry() {
        configureEverything();
        Set<Integer> anchors = entries().stream().map(e -> e.anchorId).collect(Collectors.toSet());
        Set<String> homeless = new TreeSet<>();
        for (Class<? extends Activity> page : List.of(
                SettingsActivity.class, ProtectionActivity.class)) {
            Activity activity = Robolectric.buildActivity(page).setup().get();
            collectControls(activity.findViewById(android.R.id.content), anchors, homeless);
        }
        homeless.removeAll(PART_OF.keySet());
        assertEquals(Set.of(), homeless);
        for (String owner : PART_OF.values()) assertNotNull(owner, CATALOG.entry(owner));
    }

    private void collectControls(View view, Set<Integer> anchors, Set<String> homeless) {
        if (view.getId() != View.NO_ID && view.getId() >>> 24 != 0
                && (view.hasOnClickListeners() || view instanceof EditText)
                && !anchors.contains(view.getId())) {
            String name = view.getResources().getResourceEntryName(view.getId());
            // Page chrome: back, the per-screen eye and the headers that open and close a card.
            if (!name.startsWith("btn_") && !name.endsWith("_header")) homeless.add(name);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectControls(group.getChildAt(i), anchors, homeless);
            }
        }
    }

    /** Where the user changes each stored setting; a trailing underscore marks a key family. */
    private static final Map<String, String> SETTING_KEYS = new HashMap<>();
    static {
        SETTING_KEYS.put("keep_alive_enabled", "keep_alive.switch");
        SETTING_KEYS.put("force_state", "keep_alive.force");
        SETTING_KEYS.put("trusted_network_mode", "protection.level");
        SETTING_KEYS.put("trusted_network_ssid_matching", "protection.level");
        SETTING_KEYS.put("trust_by_name", "protection.level");
        SETTING_KEYS.put("trusted_network_ids", "protection.networks");
        SETTING_KEYS.put("trusted_network_", "protection.networks");
        SETTING_KEYS.put("trusted_ssid_ids", "protection.networks");
        SETTING_KEYS.put("trusted_ssid_", "protection.networks");
        SETTING_KEYS.put("blocked_bssids", "protection.networks");
        SETTING_KEYS.put("blocked_bssid_ssid_", "protection.networks");
        SETTING_KEYS.put("blocked_bssid_name_", "protection.networks");
        SETTING_KEYS.put("blocked_ssids", "protection.networks");
        SETTING_KEYS.put("trusted_network_security_check", "protection.security_check");
        SETTING_KEYS.put("untrusted_shutdown_enabled", "protection.untrusted_shutdown");
        SETTING_KEYS.put("open_network_shutdown_enabled", "protection.open_network_shutdown");
        SETTING_KEYS.put("timer_state", "timer.start");
        SETTING_KEYS.put("timer_default_duration", "timer.default_duration");
        SETTING_KEYS.put("profile_active", "profiles.configure");
        SETTING_KEYS.put("automation_enabled", "automation.access");
        SETTING_KEYS.put("automation_token", "automation.token");
        SETTING_KEYS.put("register_webhook_enabled", "webhook.switch");
        SETTING_KEYS.put("register_webhook_url", "webhook.url");
        SETTING_KEYS.put("register_webhook_periodic_enabled", "webhook.periodic");
        SETTING_KEYS.put("register_webhook_periodic_interval", "webhook.periodic");
        SETTING_KEYS.put("hide_notification_enabled", "notifications.persistent");
        SETTING_KEYS.put("privacy_mode_enabled", "privacy.app");
        SETTING_KEYS.put("notification_privacy_enabled", "privacy.notifications");
        SETTING_KEYS.put("lockscreen_privacy_enabled", "privacy.lockscreen");
        SETTING_KEYS.put("widget_privacy_enabled", "privacy.widgets");
        SETTING_KEYS.put("app_language", "appearance.language");
        SETTING_KEYS.put("keep_display_on_enabled", "appearance.keep_display_on");
        SETTING_KEYS.put("fixed_port_enabled", "connection.fixed_port");
        SETTING_KEYS.put("fixed_port_risk_confirmed", "connection.fixed_port");
        SETTING_KEYS.put("fixed_port_all_wifi_confirmed", "connection.fixed_port");
        SETTING_KEYS.put("fixed_port_port", "connection.fixed_port_number");
        SETTING_KEYS.put("fixed_port_paired", "connection.fixed_port_pair");
        SETTING_KEYS.put("reset_key_fingerprint", "connection.reset_key");
        SETTING_KEYS.put("warnings_v1_state", "diagnostics.muted_warnings");
    }

    /** Bookkeeping, histories, migrations and one-off hints: nothing a user sets. */
    private static final Set<String> INTERNAL_KEYS = Set.of(
            "adb_wifi_enabled", "advice_banner_visible", "automation_last_rejected_at",
            "automation_rejected_count",
            "blocked_network_", "blocked_network_entries", "bssid_history_", "claim_boot",
            "claim_elapsed", "claim_run", "entries", "events", "fixed_port_active_port",
            "fixed_port_boot", "fixed_port_cleanup_required", "fixed_port_last_reason",
            "fixed_port_last_status", "fixed_port_may_be_open", "fixed_port_risk_confirmation_id",
            "fixed_port_teardown_failed", "force_expired_notice_pending", "force_expired_reason",
            "found_off_boot", "found_off_elapsed", "found_off_restore", "keep_key",
            "last_adb_port", "last_adb_port_boot", "last_desired_on", "location_asked",
            "network_prompt_at", "network_prompt_bssid", "network_prompt_history",
            "network_prompt_posted_bssid", "network_prompt_posted_label",
            "networks_location_requested", "notification_details_enabled",
            "notification_permission_requested", "observation_history_discarded",
            "onboarding_completed_version", "onboarding_existing_install",
            "onboarding_perm_self_pair_keep_key", "pairing_hint_dismissed",
            "pairing_timeout_previous", "privacy_split_initialized",
            "profile_fixed_port_consent_generation", "register_webhook_alerts_shown",
            "register_webhook_dispatch_failed", "register_webhook_dispatched_endpoint",
            "register_webhook_dispatched_url", "register_webhook_failure_since",
            "register_webhook_last_endpoint", "register_webhook_last_reported",
            "register_webhook_last_status", "register_webhook_last_success_at",
            "register_webhook_last_success_url", "register_webhook_last_url",
            "register_webhook_pending_cleanup", "register_webhook_pending_cleanup_retry_state",
            "reset_claim_owner", "reset_intent_before", "restart_on_pending_at",
            "restart_on_pending_boot", "restart_on_pending_bssid", "service_last_heartbeat",
            "session_end_reason", "timer_expired_notice_pending", "timer_expired_reason",
            "timer_shutdown_owner", "timer_shutdown_pending", "timer_shutdown_retry_count",
            "trusted_network_mode_initialized", "trusted_network_next_id", "trusted_ssid_next_id",
            "untrusted_shutdown_manual_at", "untrusted_shutdown_manual_bssid",
            "upgrade_notice_1_10_shown", "usb_profile_", "wifi_aps_feature_enabled");

    /**
     * AK-01: a new preference key fails here until it is either given its entry or listed as
     * internal. The keys come from the sources because most constants are private.
     */
    @Test
    public void everyPreferenceKeyIsAnEntryOrInternal() throws IOException {
        Set<String> unknown = new TreeSet<>(preferenceKeysInSources());
        assertTrue("the scan finds keys", unknown.contains("keep_alive_enabled"));
        unknown.removeAll(SETTING_KEYS.keySet());
        unknown.removeAll(INTERNAL_KEYS);
        assertEquals("neither mapped nor internal", Set.of(), unknown);
        for (String id : SETTING_KEYS.values()) assertNotNull(id, CATALOG.entry(id));
    }

    /** The profile fields are built from parts, so the backup rules stand in for their names. */
    @Test
    public void everyBackedUpSettingHasAnEntry() {
        for (KeepADBSettingsBackup.Rule rule : KeepADBSettingsBackup.RULES) {
            String pattern = rule.key.pattern();
            boolean profile = pattern.startsWith("profile_[1-");
            boolean mapped = SETTING_KEYS.keySet().stream().anyMatch(key ->
                    rule.key.matcher(key).matches() || pattern.startsWith(key)
                            || key.endsWith("_") && rule.key.matcher(key + "x").matches())
                    || INTERNAL_KEYS.stream().anyMatch(key -> rule.key.matcher(key).matches());
            assertTrue(pattern, profile || mapped);
        }
        assertNotNull(CATALOG.entry("profiles.configure"));
    }

    private static Set<String> preferenceKeysInSources() throws IOException {
        Path root = Paths.get("").toAbsolutePath();
        if (!Files.isDirectory(root.resolve("src/main"))) root = root.resolve("app");
        Pattern constant = Pattern.compile(
                "String (?:OBSOLETE_)?(?:KEY|PREF|PREFIX|SSID_PREFIX|USB_PROFILE_PREFIX)"
                        + "(?:_[A-Z0-9_]+)?\\s*=\\s*\"([a-z][a-z0-9_]+)\"");
        Set<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(root.resolve("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java"))
                    .collect(Collectors.toList())) {
                Matcher matcher = constant.matcher(
                        new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                while (matcher.find()) keys.add(matcher.group(1));
            }
        }
        return keys;
    }

    // Prerequisites and availability

    @Test
    public void dependentEntriesNameTheirPrerequisiteUntilItIsMet() {
        Map<String, String> expected = new HashMap<>();
        expected.put("connection.pairing_expiry", "connection.grant");
        expected.put("connection.fixed_port_pair", "connection.fixed_port");
        expected.put("connection.fixed_port_activate", "connection.fixed_port");
        expected.put("keep_alive.switch", "connection.grant");
        expected.put("keep_alive.force", "connection.grant");
        expected.put("protection.untrusted_shutdown", "connection.grant");
        expected.put("protection.open_network_shutdown", "connection.grant");
        expected.put("timer.start", "connection.grant");
        expected.put("profiles.fixed_port", "connection.fixed_port");
        expected.put("automation.token", "automation.access");
        expected.put("automation.new_token", "automation.access");
        expected.put("webhook.switch", "webhook.url");
        expected.put("webhook.copy_url", "webhook.url");
        expected.put("webhook.copy_endpoint", "webhook.url");
        expected.put("webhook.periodic", "webhook.url");
        expected.put("webhook.vpn_battery", "webhook.url");
        expected.put("webhook.vpn_settings", "webhook.url");
        assertEquals(expected, unmet());

        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs().edit().putString("register_webhook_url", "https://host.example/x")
                .putBoolean("fixed_port_enabled", true).commit();
        Map<String, String> second = unmet();
        assertEquals("keep_alive.switch", second.get("protection.untrusted_shutdown"));
        assertEquals("webhook.switch", second.get("webhook.periodic"));
        assertEquals("connection.fixed_port_pair", second.get("profiles.fixed_port"));
        assertNull("force mode turns Keep-Alive on itself", second.get("keep_alive.force"));

        configureEverything();
        assertEquals(Map.of(), unmet());
    }

    private Map<String, String> unmet() {
        Map<String, String> unmet = new HashMap<>();
        for (Catalog.Entry entry : entries()) {
            Catalog.Entry missing = CATALOG.unmetPrerequisite(app, entry);
            if (missing != null) unmet.put(entry.id, missing.id);
        }
        return unmet;
    }

    @Test
    public void entriesWithoutAnythingToActOnAreUnavailable() {
        assertEquals(Set.of("connection.reset_key", "connection.fixed_port_delete",
                "timer.extend", "timer.remove", "webhook.copy_endpoint"), unavailable());
        configureEverything();
        assertEquals("a paired port needs no pairing", Set.of("connection.fixed_port_pair",
                "timer.extend", "timer.remove"), unavailable());
    }

    @Test
    @Config(sdk = 30)
    public void theSecurityCheckNeedsAndroid12() {
        assertTrue(unavailable().contains("protection.security_check"));
    }

    private Set<String> unavailable() {
        return entries().stream().filter(e -> !e.isAvailable(app)).map(e -> e.id)
                .collect(Collectors.toSet());
    }

    // Texts and search

    /**
     * Headings of the approved design that 1.18.0 has no string for. Adding the string and its ID
     * here must work without touching this test, so it only forbids further gaps.
     */
    private static final Set<String> TITLES_WITHOUT_A_STRING = Set.of("connection_protection",
            "automation_integrations", "app_help", "connection", "home", "appearance", "help");

    private static final Pattern NOT_PLAIN = Pattern.compile("%(\\d+\\$)?[sd]|://");

    /** S-3: a text with a placeholder would need a stored value to read well. */
    @Test
    public void everyTextIsPlainInEveryLanguage() {
        for (Context localized : languages()) {
            for (Catalog.Group group : CATALOG.groups) {
                assertHeading(localized, group.id, group.titleRes);
                for (Catalog.Topic topic : group.topics) {
                    assertHeading(localized, topic.id, topic.titleRes);
                    for (Catalog.Entry entry : topic.entries) {
                        assertPlain(localized, entry.id, entry.titleRes);
                        for (int term : entry.terms()) assertPlain(localized, entry.id, term);
                    }
                }
            }
        }
    }

    private static void assertHeading(Context context, String id, int titleRes) {
        if (titleRes == 0) {
            assertTrue(id + " has no title", TITLES_WITHOUT_A_STRING.contains(id));
        } else {
            assertPlain(context, id, titleRes);
        }
    }

    private static void assertPlain(Context context, String id, int textRes) {
        String text = context.getString(textRes);
        assertFalse(id + " is blank", text.trim().isEmpty());
        assertFalse(id + ": " + text, NOT_PLAIN.matcher(text).find());
    }

    /** #1442: in every language the local word for timer also finds the shortcut duration. */
    @Test
    public void everyEntryIsFoundByItsTitleInEveryLanguage() {
        configureEverything();
        for (Context localized : languages()) {
            String language = localized.getResources().getConfiguration().getLocales().toLanguageTags();
            assertTrue(language, search(localized, localized.getString(R.string.timer_action_open))
                    .contains("timer.default_duration"));
            for (Catalog.Entry entry : entries()) {
                if (!entry.isAvailable(app)) continue;
                assertTrue(language + " " + entry.id, search(localized,
                        localized.getString(entry.titleRes)).contains(entry.id));
            }
        }
    }

    @Test
    public void purposesAndSynonymsFindTheFunction() {
        Context english = language("en");
        assertFound(english, "tasker", "automation.access");
        assertFound(english, "bssid", "protection.networks");
        assertFound(english, "vpn", "webhook.vpn_battery");
        assertFound(english, "restart", "keep_alive.switch");
        assertFound(english, "reinstall", "diagnostics.backup_export");
        assertFound(english, "every hour", "webhook.periodic");
        assertFound(english, "wifi names", "privacy.app");
        Context german = language("de");
        assertFound(german, "timer", "timer.default_duration");
        assertFound(german, "sprache", "appearance.language");
        assertFound(german, "MACRODROID", "automation.access");
    }

    /** S-2: an option that is off or not ready yet is still found, together with its reason. */
    @Test
    public void dependentEntriesAreFoundWhileTheirPrerequisiteIsUnmet() {
        assertFound(language("en"), "access token", "automation.token");
        assertFound(language("en"), "periodic refresh", "webhook.periodic");
    }

    private void assertFound(Context context, String query, String id) {
        List<String> found = search(context, query);
        assertTrue(query + " finds " + found, found.contains(id));
    }

    /** S-3: stored values are never searched. */
    @Test
    public void privateValuesAreNotSearchable() {
        configureEverything();
        prefs().edit().putString("automation_token", "f00dfeedcafe")
                .putStringSet("blocked_ssids", Set.of("HomeSweetNet")).commit();
        assertFalse(search(app, "webhook").isEmpty());
        for (String secret : new String[]{"secret-host", "secret-path", "192.168", "41234",
                "f00dfeedcafe", "HomeSweetNet", "9C:4E"}) {
            assertEquals(secret, List.of(), search(app, secret));
        }
    }

    private Context language(String tag) {
        Configuration configuration = new Configuration(app.getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(tag));
        return app.createConfigurationContext(configuration);
    }

    private List<Context> languages() {
        List<Context> contexts = new ArrayList<>();
        for (KeepADBLocaleHelper.LanguageItem item : KeepADBLocaleHelper.SUPPORTED_LANGUAGES) {
            if (!item.tag.isEmpty()) contexts.add(language(item.tag));
        }
        assertTrue("all shipped languages", contexts.size() >= 29);
        return contexts;
    }
}
