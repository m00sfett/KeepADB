package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.ViewGroup;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.catalog.Catalog.Entry;
import de.hohnepeople.keepadb.catalog.Catalog.Group;
import de.hohnepeople.keepadb.catalog.Catalog.Page;
import de.hohnepeople.keepadb.catalog.Catalog.Topic;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;
import de.hohnepeople.keepadb.ui.KeepADBThemeMode;

/**
 * #1441: registers every shipped KeepADB function in the {@link Catalog}, in the three groups and
 * thirteen topics of the approved design. A new function needs one entry here, a new topic one
 * {@link #topic} call and its {@link SettingsPage}: the overview, the pages and the search follow.
 *
 * <p>The IDs are stable; the page and control behind an ID are where the app shows it now and move
 * with it. Not listed, because Settings has nothing to open for
 * them: the widget configuration (it needs the ID of a placed widget) and plain status texts.
 */
final class KeepADBSettingsCatalog {
    private static final String GRANT = "connection.grant";
    private static final String WIFI_ADB = "connection.wifi_adb";
    private static final String FIXED_PORT = "connection.fixed_port";
    private static final String FIXED_PORT_PAIR = "connection.fixed_port_pair";
    private static final String FIXED_PORT_DELETE = "connection.fixed_port_delete";
    private static final String KEEP_ALIVE = "keep_alive.switch";
    private static final String AUTOMATION = "automation.access";
    private static final String WEBHOOK = "webhook.switch";
    private static final String WEBHOOK_URL = "webhook.url";

    private static final int[] TIMER_DURATIONS = {
            R.string.timer_duration_15m, R.string.timer_duration_30m, R.string.timer_duration_1h,
            R.string.timer_duration_2h, R.string.timer_duration_4h, R.string.timer_duration_8h,
            R.string.timer_duration_24h};

    /** Creates the page of a topic inside the settings. */
    private interface PageFactory {
        SettingsPage create(SettingsActivity activity, ViewGroup container);
    }

    // Filled by topic() while CATALOG is built, so they have to stand before it.
    /** Topic ID to the current value its row shows; reads the stored state only. */
    private static final Map<String, Function<Context, String>> VALUES = new HashMap<>();
    private static final Map<String, PageFactory> PAGES = new HashMap<>();

    static final Catalog CATALOG = new Catalog(
            new Group("connection_protection", R.string.settings_group_connection,
                    connection(), keepAlive(), protection()),
            new Group("automation_integrations", R.string.settings_group_automation, timer(),
                    profiles(), automation(), webhook()),
            new Group("app_help", R.string.settings_group_app, home(), notifications(), privacy(),
                    appearance(), diagnostics(), help()));

    private KeepADBSettingsCatalog() {}

    /** The one registration of a topic; {@code page} is null for a topic with its own screen. */
    private static Topic topic(String id, int titleRes, Function<Context, String> value,
            PageFactory page, Entry... entries) {
        VALUES.put(id, value);
        if (page != null) PAGES.put(id, page);
        return new Topic(id, titleRes, entries);
    }

    /** What the overview shows next to the topic's title. */
    static String value(Context context, Topic topic) {
        return VALUES.get(topic.id).apply(context);
    }

    /** Adds the topic's hidden page to {@code container}; null if its page is another screen. */
    static SettingsPage createPage(SettingsActivity activity, ViewGroup container, Topic topic) {
        PageFactory factory = PAGES.get(topic.id);
        return factory == null ? null : factory.create(activity, container);
    }

    private static Topic connection() {
        return topic("connection", R.string.settings_topic_connection,
                KeepADBSettingsCatalog::connectionValue, SettingsConnectionPage::new,
                permission(GRANT, R.string.onboarding_perm_system_title,
                        KeepADBOnboarding.ITEM_SYSTEM)
                        .describedBy(R.string.onboarding_perm_system_body, R.string.setup_title,
                                R.string.setup_body, R.string.selfpair_start_button,
                                R.string.onboarding_perm_browser_toggle)
                        .satisfiedWhen(KeepADB::hasPermission),
                new Entry(WIFI_ADB, R.string.toggle_label, KeepADBSettingsCatalog::main, R.id.toggle)
                        .describedBy(R.string.toggle_subtext)
                        .requires(GRANT)
                        .satisfiedWhen(KeepADBSettingsCatalog::isWifiAdbNotOff)
                        .availableWhen(KeepADBSettingsCatalog::isHomeUsable),
                new Entry("connection.endpoint", R.string.notification_channel_name,
                        KeepADBSettingsCatalog::main, R.id.endpoint_row)
                        .describedBy(R.string.endpoint_copy_action, R.string.endpoint_searching,
                                R.string.endpoint_unavailable),
                // The row copies on a tap only while Home knows an address; Home forgets it without
                // the grant.
                new Entry("connection.copy_connect", R.string.endpoint_copy_action,
                        KeepADBSettingsCatalog::main, R.id.endpoint_row)
                        .availableWhen(context -> KeepADB.hasPermission(context)
                                && isHomeUsable(context)
                                && KeepADBEndpointCoordinator.snapshot().host != null),
                permission("connection.keep_grants", R.string.onboarding_perm_unused_title,
                        KeepADBOnboarding.ITEM_UNUSED_APP)
                        .describedBy(R.string.onboarding_perm_unused_body),
                settings("connection.reset_key", R.string.reset_key_warning_label,
                        R.id.settings_reset_key)
                        .describedBy(R.string.reset_key_delete, R.string.selfpair_keep_key_why)
                        .availableWhen(KeepADBResetKey::isStored),
                settings("connection.pair_computer", R.string.connect_help_title,
                        R.id.settings_connect_help)
                        .describedBy(R.string.connect_help_copy_pair,
                                R.string.connect_help_step_pair, R.string.connect_help_step_connect),
                settings("connection.pairing_expiry", R.string.pairing_timeout_toggle,
                        R.id.settings_pairing_toggle)
                        .describedBy(R.string.pairing_timeout_title,
                                R.string.pairing_timeout_explanation)
                        .requires(GRANT)
                        .availableWhen(context -> !KeepADB.hasPermission(context)
                                || KeepADBPairingTimeout.read(context) != null),
                settings("connection.developer_options", R.string.selfpair_open_developer_options,
                        R.id.settings_pairing_open_developer)
                        .describedBy(R.string.pairing_timeout_revoke_hint),
                settings(FIXED_PORT, R.string.fixed_port_toggle,
                        R.id.settings_fixed_port_toggle)
                        .describedBy(R.string.fixed_port_section_title, R.string.fixed_port_subtext)
                        .satisfiedWhen(KeepADBPreferences::isFixedPortEnabled),
                settings("connection.fixed_port_number", R.string.fixed_port_port_label,
                        R.id.settings_fixed_port_port)
                        .describedBy(R.string.fixed_port_section_title)
                        // Switching off normally closes the port; if it may still be open then,
                        // only the cleanup is left.
                        .requiresOff(FIXED_PORT)
                        .requires(FIXED_PORT_DELETE),
                settings(FIXED_PORT_PAIR, R.string.fixed_port_pair,
                        R.id.settings_fixed_port_pair)
                        .describedBy(R.string.fixed_port_section_title, R.string.fixed_port_repair)
                        .requires(FIXED_PORT)
                        .satisfiedWhen(KeepADBPreferences::isFixedPortPaired)
                        .availableWhen(context -> !KeepADBPreferences.isFixedPortPaired(context)
                                || FixedPortResult.Reason.NEEDS_REPAIR.name()
                                        .equals(KeepADBFixedPort.lastReason(context))),
                settings("connection.fixed_port_activate", R.string.fixed_port_activate,
                        R.id.settings_fixed_port_activate)
                        .describedBy(R.string.fixed_port_section_title)
                        .requires(FIXED_PORT, FIXED_PORT_PAIR, WIFI_ADB)
                        .availableWhen(context -> !KeepADBFixedPort.isActive(context)
                                && !KeepADBFixedPort.isActivating()),
                settings(FIXED_PORT_DELETE, R.string.fixed_port_delete,
                        R.id.settings_fixed_port_delete)
                        .describedBy(R.string.fixed_port_section_title)
                        .satisfiedWhen(context -> !KeepADBFixedPort.portMayBeOpen(context))
                        .availableWhen(context -> KeepADBPreferences.isFixedPortEnabled(context)
                                || KeepADBPreferences.isFixedPortPaired(context)
                                || KeepADBFixedPort.portMayBeOpen(context)
                                || KeepADBFixedPort.isCleanupRequired(context)));
    }

    private static Topic keepAlive() {
        return topic("keep_alive", R.string.keep_alive_toggle,
                KeepADBSettingsCatalog::keepAliveValue, SettingsKeepAlivePage::new,
                settings(KEEP_ALIVE, R.string.keep_alive_toggle,
                        R.id.settings_keep_alive_switch)
                        .describedBy(R.string.keep_alive_subtext,
                                R.string.onboarding_keep_alive_question,
                                R.string.onboarding_keep_alive_on_body)
                        .requires(GRANT)
                        .satisfiedWhen(KeepADBPreferences::isKeepAliveEnabled)
                        .availableWhen(KeepADBSettingsCatalog::isHomeUsable),
                // Starting force mode turns Keep-Alive on, so only the grant is required.
                new Entry("keep_alive.force", R.string.force_section_title,
                        ProtectionActivity::forceIntent, R.id.settings_force_panel)
                        .describedBy(R.string.force_section_hint, R.string.force_action_end,
                                R.string.force_action_change,
                                R.string.onboarding_protection_force_title)
                        .requires(GRANT),
                permission("keep_alive.battery", R.string.onboarding_perm_battery_title,
                        KeepADBOnboarding.ITEM_BATTERY)
                        .describedBy(R.string.battery_optimization_body));
    }

    private static Topic protection() {
        return topic("protection", R.string.protection_title,
                KeepADBProtectionSummary::text, null,
                new Entry("protection.current_network", R.string.network_current_title,
                        ProtectionActivity::intent, R.id.settings_network_status_panel)
                        .describedBy(R.string.network_action_decide,
                                R.string.network_action_allow_ap),
                new Entry("protection.level", R.string.onboarding_protection_title,
                        ProtectionActivity::levelIntent, R.id.protection_level_panel)
                        .describedBy(R.string.onboarding_protection_question,
                                R.string.force_level_maximum, R.string.force_level_balanced),
                new Entry("protection.networks", R.string.networks_title,
                        NetworkListActivity::intent, R.id.networks_root)
                        .describedBy(R.string.networks_intro, R.string.networks_glossary_ssid,
                                R.string.networks_glossary_bssid, R.string.networks_badge_trusted,
                                R.string.network_badge_blocked, R.string.networks_action_block,
                                R.string.networks_action_unblock, R.string.networks_action_untrust,
                                R.string.networks_action_rename, R.string.networks_section_recent),
                permission("protection.location", R.string.onboarding_perm_location_title,
                        KeepADBOnboarding.ITEM_LOCATION)
                        .describedBy(R.string.onboarding_perm_location_body),
                new Entry("protection.background", R.string.network_background_title,
                        ProtectionActivity::intent, R.id.settings_network_background_panel)
                        .describedBy(R.string.onboarding_perm_background_body),
                new Entry("protection.untrusted_shutdown", R.string.untrusted_shutdown_title,
                        ProtectionActivity::intent, R.id.settings_untrusted_shutdown_toggle)
                        .describedBy(R.string.protection_automatic_title,
                                R.string.untrusted_shutdown_hint)
                        .requires(KEEP_ALIVE),
                new Entry("protection.open_network_shutdown", R.string.open_network_shutdown_title,
                        ProtectionActivity::intent, R.id.settings_open_network_shutdown_toggle)
                        .describedBy(R.string.protection_automatic_title,
                                R.string.open_network_shutdown_hint)
                        .requires(KEEP_ALIVE),
                new Entry("protection.security_check", R.string.security_check_title,
                        ProtectionActivity::intent, R.id.settings_security_check_toggle)
                        .describedBy(R.string.protection_automatic_title,
                                R.string.security_check_hint)
                        .availableWhen(context -> KeepADBNetworkSecurity.isSupported()));
    }

    private static Topic timer() {
        return topic("timer", R.string.timer_action_open,
                KeepADBSettingsCatalog::timerValue, SettingsTimerPage::new,
                settings("timer.start", R.string.timer_action_open,
                        R.id.timer_start)
                        .describedBy(TIMER_DURATIONS)
                        .requires(GRANT)
                        .availableWhen(context -> KeepADBTimer.status(context) == null
                                && isHomeUsable(context)),
                settings("timer.extend", R.string.notification_action_extend,
                        R.id.timer_extend)
                        .requires(GRANT)
                        .availableWhen(context -> {
                            KeepADBTimer.Status status = KeepADBTimer.status(context);
                            return status != null && status.canExtend() && isHomeUsable(context);
                        }),
                settings("timer.remove", R.string.timer_action_no_limit,
                        R.id.timer_no_limit)
                        .requires(GRANT)
                        .availableWhen(context -> KeepADBTimer.status(context) != null
                                && isHomeUsable(context)),
                settings("timer.default_duration", R.string.settings_timer_default_title,
                        R.id.settings_timer_default_row)
                        .describedBy(TIMER_DURATIONS));
    }

    /** Which of the three profiles is meant is the user's choice, so all lead to that choice. */
    private static Topic profiles() {
        return topic("profiles", R.string.settings_profiles_title,
                KeepADBSettingsCatalog::profilesValue, SettingsProfilesPage::new,
                settings("profiles.configure", R.string.settings_profiles_title,
                        R.id.settings_profiles_rows)
                        .describedBy(R.string.profile_intro, R.string.profile_name_title,
                                R.string.profile_off_help, R.string.profile_delete),
                settings("profiles.tile", R.string.profile_add_tile,
                        R.id.settings_profiles_rows)
                        .describedBy(R.string.profile_intro),
                settings("profiles.fixed_port", R.string.profile_fixed_port_option,
                        R.id.settings_profiles_rows)
                        .describedBy(R.string.profile_fixed_port_confirm)
                        .requires(FIXED_PORT_PAIR));
    }

    private static Topic automation() {
        return topic("automation", R.string.settings_automation_title,
                KeepADBSettingsCatalog::automationValue, SettingsAutomationPage::new,
                settings(AUTOMATION, R.string.settings_automation_toggle,
                        R.id.settings_automation_toggle)
                        .describedBy(R.string.settings_automation_subtext)
                        .satisfiedWhen(KeepADBPreferences::isAutomationEnabled),
                settings("automation.token", R.string.settings_automation_token_label,
                        R.id.settings_automation_token)
                        .describedBy(R.string.settings_automation_token_copy,
                                R.string.settings_automation_rejected_none)
                        .requires(AUTOMATION),
                settings("automation.new_token", R.string.settings_automation_token_regenerate,
                        R.id.settings_automation_token_regenerate)
                        .describedBy(R.string.settings_automation_token_label)
                        .requires(AUTOMATION),
                settings("automation.guide", R.string.settings_automation_docs,
                        R.id.settings_automation_docs)
                        .describedBy(R.string.settings_automation_subtext));
    }

    private static Topic webhook() {
        return topic("webhook", R.string.webhook_status_title,
                KeepADBSettingsCatalog::webhookValue, SettingsWebhookPage::new,
                settings(WEBHOOK, R.string.settings_webhook_toggle,
                        R.id.settings_webhook_header_toggle)
                        .describedBy(R.string.settings_webhook_title,
                                R.string.settings_webhook_subtext)
                        .requires(WEBHOOK_URL)
                        .satisfiedWhen(KeepADBPreferences::isRegisterWebhookEnabled),
                settings(WEBHOOK_URL, R.string.settings_webhook_url_label,
                        R.id.settings_webhook_url)
                        .describedBy(R.string.settings_webhook_btn_save,
                                R.string.settings_webhook_btn_clear)
                        .satisfiedWhen(context -> WebhookUrlCodec.isValid(
                                KeepADBPreferences.getRegisterWebhookUrl(context))),
                settings("webhook.copy_url", R.string.webhook_copy_url_action,
                        R.id.webhook_url_copy)
                        .requires(WEBHOOK),
                settings("webhook.copy_endpoint", R.string.webhook_copy_endpoint_action,
                        R.id.webhook_endpoint_copy)
                        .requires(WEBHOOK)
                        .availableWhen(context -> KeepADBWebhookStatusText.copyableEndpoint(
                                WebhookReportPrefs.getWebhookLastReportedEndpoint(context)) != null
                                && !WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED.equals(
                                        WebhookReportPrefs.getWebhookLastReportStatus(context))),
                settings("webhook.periodic", R.string.settings_webhook_periodic_toggle,
                        R.id.settings_webhook_periodic_toggle)
                        .describedBy(R.string.settings_webhook_periodic_subtext,
                                R.string.settings_webhook_periodic_interval_15m,
                                R.string.settings_webhook_periodic_interval_30m,
                                R.string.settings_webhook_periodic_interval_1h,
                                R.string.settings_webhook_periodic_interval_4h,
                                R.string.settings_webhook_periodic_interval_12h,
                                R.string.settings_webhook_periodic_interval_24h)
                        .requires(WEBHOOK),
                new Entry("webhook.history", R.string.settings_webhook_history_button,
                        ReportHistoryActivity::intent, R.id.report_history_scroll)
                        .describedBy(R.string.settings_webhook_history_subtext,
                                R.string.report_history_clear),
                settings("webhook.vpn_battery", R.string.settings_webhook_vpn_battery_button,
                        R.id.settings_webhook_vpn_battery)
                        .describedBy(R.string.settings_webhook_vpn_hint)
                        .requires(WEBHOOK),
                settings("webhook.vpn_settings", R.string.settings_webhook_vpn_settings_button,
                        R.id.settings_webhook_vpn_settings)
                        .describedBy(R.string.settings_webhook_vpn_hint)
                        .requires(WEBHOOK));
    }

    private static Topic home() {
        return topic("home", R.string.settings_topic_home,
                KeepADBSettingsCatalog::homeValue, SettingsHomePage::new,
                settings("home.setup_assistant", R.string.settings_onboarding_title,
                        R.id.settings_onboarding_row)
                        .describedBy(R.string.onboarding_title));
    }

    private static Topic notifications() {
        return topic("notifications", R.string.notification_permission_panel_title,
                KeepADBSettingsCatalog::notificationsValue, SettingsNotificationsPage::new,
                settings("notifications.persistent", R.string.settings_hide_notification_toggle,
                        R.id.settings_hide_notification_toggle)
                        .describedBy(R.string.settings_hide_notification_subtext,
                                R.string.settings_hide_notification_subtext_keepalive)
                        .requiresOff(KEEP_ALIVE),
                permission("notifications.permission",
                        R.string.notification_permission_request_button,
                        KeepADBOnboarding.ITEM_NOTIFICATIONS)
                        .describedBy(R.string.notification_permission_panel_body)
                        .availableWhen(
                                context -> OnboardingPermissions.hasNotificationPermission()));
    }

    private static Topic privacy() {
        return topic("privacy", R.string.privacy_switches_title,
                KeepADBSettingsCatalog::privacyValue, SettingsPrivacyPage::new,
                settings("privacy.app", R.string.privacy_app_title,
                        R.id.privacy_switch_app)
                        .describedBy(R.string.privacy_app_body),
                settings("privacy.notifications", R.string.privacy_notifications_title,
                        R.id.privacy_switch_notifications)
                        .describedBy(R.string.privacy_notifications_body),
                settings("privacy.lockscreen", R.string.privacy_lockscreen_title,
                        R.id.privacy_switch_lockscreen)
                        .describedBy(R.string.privacy_lockscreen_body),
                settings("privacy.widgets", R.string.privacy_widgets_title,
                        R.id.privacy_switch_widgets)
                        .describedBy(R.string.privacy_widgets_body));
    }

    private static Topic appearance() {
        return topic("appearance", R.string.settings_topic_appearance,
                KeepADBSettingsCatalog::appearanceValue, SettingsAppearancePage::new,
                settings("appearance.theme", R.string.settings_theme_title,
                        R.id.settings_theme_choice)
                        .describedBy(R.string.settings_theme_system, R.string.settings_theme_light,
                                R.string.settings_theme_dark),
                settings("appearance.language", R.string.settings_language_menu_label,
                        R.id.settings_language_row)
                        .describedBy(R.string.settings_language_dialog_title,
                                R.string.settings_language_system_default),
                settings("appearance.keep_display_on", R.string.settings_keep_display_on_toggle,
                        R.id.settings_keep_display_on_toggle)
                        .describedBy(R.string.settings_section_display,
                                R.string.settings_keep_display_on_subtext));
    }

    private static Topic diagnostics() {
        return topic("diagnostics", R.string.settings_diagnostics_title,
                KeepADBSettingsCatalog::diagnosticsValue, SettingsDiagnosticsPage::new,
                settings("diagnostics.export", R.string.settings_diagnostics_export,
                        R.id.settings_diagnostics_export)
                        .describedBy(R.string.settings_diagnostics_subtext),
                new Entry("diagnostics.muted_warnings", R.string.warnings_muted,
                        context -> new Intent(context, WarningsActivity.class)
                                .putExtra(WarningsActivity.EXTRA_MUTES, true),
                        R.id.warnings_content)
                        .describedBy(R.string.warnings_muted_hint, R.string.warnings_reset,
                                R.string.warnings_title),
                settings("diagnostics.backup_export", R.string.settings_backup_export,
                        R.id.settings_backup_export)
                        .describedBy(R.string.settings_backup_title,
                                R.string.settings_backup_subtext),
                settings("diagnostics.backup_import", R.string.settings_backup_import,
                        R.id.settings_backup_import)
                        .describedBy(R.string.settings_backup_title,
                                R.string.settings_backup_subtext),
                // Not EXTRA_SHOW_RESET: opening a result must not already ask to reset.
                settings("diagnostics.reset", R.string.settings_reset_app,
                        R.id.settings_reset_app)
                        .describedBy(R.string.reset_revoke_title));
    }

    private static Topic help() {
        return topic("help", R.string.settings_topic_help,
                KeepADBSettingsCatalog::helpValue, SettingsHelpPage::new,
                settings("help.report_problem", R.string.settings_issue_report_button,
                        R.id.settings_issue_report)
                        .describedBy(R.string.feedback_type_bug, R.string.feedback_type_translation),
                settings("help.feedback", R.string.settings_general_feedback,
                        R.id.settings_general_feedback)
                        .describedBy(R.string.feedback_type, R.string.feedback_type_suggestion),
                settings("help.about", R.string.settings_section_version,
                        R.id.settings_version_panel)
                        .describedBy(R.string.settings_license_line));
    }

    /**
     * Home hides the timer and locks its switches while Android refuses the read although the grant
     * is there (#580); no step in the app helps then. Without the grant that comes first.
     */
    private static boolean isHomeUsable(Context context) {
        return !KeepADB.hasPermission(context)
                || KeepADB.isEnabledOrNull(context, "settings_catalog") != null;
    }

    /**
     * Only a positively known "off" counts, like on the fixed-port card (#1141). Changes nothing;
     * a refused read is reported to the diagnostics like everywhere else (#582, throttled).
     */
    private static boolean isWifiAdbNotOff(Context context) {
        return !Boolean.FALSE.equals(KeepADB.isEnabledOrNull(context, "settings_catalog"));
    }

    private static Intent main(Context context) {
        return new Intent(context, MainActivity.class);
    }

    /** An entry on the page of its topic inside the settings. */
    private static Entry settings(String id, int titleRes, int anchorId) {
        return new Entry(id, titleRes, context -> SettingsActivity.entryIntent(context, id), anchorId);
    }

    /** A row of the assistant's permissions step, which finds and focuses its item by itself. */
    private static Entry permission(String id, int titleRes, String item) {
        return new Entry(id, titleRes, context -> OnboardingActivity
                .stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS)
                .putExtra(OnboardingActivity.EXTRA_FOCUS_ITEM, item), 0);
    }

    // The current value of each topic: what the user looks for first, in one short line.

    private static String connectionValue(Context context) {
        if (!KeepADB.hasPermission(context)) return context.getString(R.string.home_reason_permission);
        if (KeepADBFixedPort.isActive(context)) {
            return context.getString(R.string.settings_value_fixed_port,
                    KeepADBFixedPort.activePort(context));
        }
        return context.getString(KeepADBPairingTimeout.isOff(context)
                ? R.string.pairing_timeout_status_never : R.string.settings_value_granted);
    }

    private static String keepAliveValue(Context context) {
        if (KeepADBForceMode.isActive(context)) return context.getString(R.string.force_section_title);
        String value = onOrOff(context, KeepADBPreferences.isKeepAliveEnabled(context));
        if (KeepADB.getState(context) != KeepADB.State.OFF_KEEP_ALIVE_WAITING) return value;
        return value + " · " + context.getString(KeepADBTimerSection.waitingReason(
                KeepADBService.isWifiConnected(context), KeepAliveWaitingDetail.resolve(context)));
    }

    private static String timerValue(Context context) {
        KeepADBTimer.Status timer = KeepADBTimer.status(context);
        return timer == null
                ? context.getString(R.string.settings_value_timer_default, KeepADBTimerText.duration(
                        context, KeepADBPreferences.getTimerDefaultDuration(context)))
                : context.getString(R.string.timer_status_running,
                        KeepADBForceMode.formatEnd(context, timer.endsAtWallMs),
                        KeepADBTimerText.remaining(context, timer.remainingMs));
    }

    private static String profilesValue(Context context) {
        return context.getString(R.string.settings_profiles_summary,
                KeepADBProfiles.configuredCount(context), KeepADBProfiles.SLOTS);
    }

    private static String automationValue(Context context) {
        return onOrOff(context, KeepADBPreferences.isAutomationEnabled(context));
    }

    private static String webhookValue(Context context) {
        if (!WebhookUrlCodec.isValid(KeepADBPreferences.getRegisterWebhookUrl(context))) {
            return context.getString(R.string.overview_delivery_unconfigured);
        }
        return KeepADBPreferences.isRegisterWebhookEnabled(context)
                ? KeepADBWebhookStatusText.headerStatus(context) : onOrOff(context, false);
    }

    private static String homeValue(Context context) {
        return context.getString(R.string.onboarding_settings_summary,
                KeepADBForceNotice.levelLabel(context),
                onOrOff(context, KeepADBPreferences.isKeepAliveEnabled(context)));
    }

    private static String notificationsValue(Context context) {
        return OnboardingPermissions.isNotificationMissing(context)
                ? context.getString(R.string.settings_value_not_allowed)
                : persistentNotification(context);
    }

    /** Android shows the notification of the Keep-Alive service whatever the user chose. */
    static String persistentNotification(Context context) {
        return onOrOff(context, KeepADBPreferences.isKeepAliveEnabled(context)
                || !KeepADBPreferences.isNotificationHidden(context));
    }

    private static String privacyValue(Context context) {
        boolean[] switches = {KeepADBPreferences.isAppPrivacyEnabled(context),
                KeepADBPreferences.isNotificationPrivacyEnabled(context),
                KeepADBPreferences.isLockScreenPrivacyEnabled(context),
                KeepADBPreferences.isWidgetPrivacyEnabled(context)};
        int on = 0;
        for (boolean enabled : switches) if (enabled) on++;
        return context.getString(R.string.settings_value_privacy, on, switches.length);
    }

    private static String appearanceValue(Context context) {
        KeepADBThemeMode mode = KeepADBPreferences.getThemeMode(context);
        return context.getString(mode == KeepADBThemeMode.LIGHT ? R.string.settings_theme_light
                : mode == KeepADBThemeMode.DARK ? R.string.settings_theme_dark
                : R.string.settings_theme_system) + " · " + KeepADBLocaleHelper.getLanguageDisplayName(
                        context, KeepADBLocaleHelper.getSelectedLanguageTag(context));
    }

    private static String diagnosticsValue(Context context) {
        return context.getString(HomeStatusController.current(context).stateRes);
    }

    private static String helpValue(Context context) {
        try {
            return Objects.requireNonNullElse(context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName, "");
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static String onOrOff(Context context, boolean on) {
        return context.getString(on ? R.string.onboarding_value_on : R.string.onboarding_value_off);
    }
}
