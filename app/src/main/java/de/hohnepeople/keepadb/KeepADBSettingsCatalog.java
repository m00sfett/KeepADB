package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.catalog.Catalog.Entry;
import de.hohnepeople.keepadb.catalog.Catalog.Group;
import de.hohnepeople.keepadb.catalog.Catalog.Page;
import de.hohnepeople.keepadb.catalog.Catalog.Topic;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;

/**
 * #1441: registers every shipped KeepADB function in the {@link Catalog}, in the three groups and
 * thirteen topics of the approved design. A new function needs one entry here.
 *
 * <p>The IDs are stable; the page and control behind an ID are where the app shows it now and move
 * with it. A title of 0 waits for its string. Not listed, because Settings has nothing to open for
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

    static final Catalog CATALOG = new Catalog(
            new Group("connection_protection", 0, connection(), keepAlive(), protection()),
            new Group("automation_integrations", 0, timer(), profiles(), automation(), webhook()),
            new Group("app_help", 0, home(), notifications(), privacy(), appearance(),
                    diagnostics(), help()));

    private KeepADBSettingsCatalog() {}

    private static Topic connection() {
        Page pairings = settings(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT);
        Page fixedPort = settings(SettingsActivity.EXTRA_FOCUS_FIXED_PORT);
        return new Topic("connection", 0,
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
                new Entry("connection.reset_key", R.string.reset_key_warning_label, pairings,
                        R.id.settings_reset_key)
                        .describedBy(R.string.reset_key_delete, R.string.selfpair_keep_key_why)
                        .availableWhen(KeepADBResetKey::isStored),
                new Entry("connection.pair_computer", R.string.connect_help_title,
                        KeepADBSettingsCatalog::main, R.id.connect_help)
                        .describedBy(R.string.connect_help_copy_pair,
                                R.string.connect_help_step_pair, R.string.connect_help_step_connect),
                new Entry("connection.pairing_expiry", R.string.pairing_timeout_toggle, pairings,
                        R.id.settings_pairing_toggle)
                        .describedBy(R.string.pairing_timeout_title,
                                R.string.pairing_timeout_explanation)
                        .requires(GRANT)
                        .availableWhen(context -> !KeepADB.hasPermission(context)
                                || KeepADBPairingTimeout.read(context) != null),
                new Entry("connection.developer_options", R.string.selfpair_open_developer_options,
                        pairings, R.id.settings_pairing_open_developer)
                        .describedBy(R.string.pairing_timeout_revoke_hint),
                new Entry(FIXED_PORT, R.string.fixed_port_toggle, fixedPort,
                        R.id.settings_fixed_port_toggle)
                        .describedBy(R.string.fixed_port_section_title, R.string.fixed_port_subtext)
                        .satisfiedWhen(KeepADBPreferences::isFixedPortEnabled),
                new Entry("connection.fixed_port_number", R.string.fixed_port_port_label, fixedPort,
                        R.id.settings_fixed_port_port)
                        .describedBy(R.string.fixed_port_section_title)
                        // Switching off normally closes the port; if it may still be open then,
                        // only the cleanup is left.
                        .requiresOff(FIXED_PORT)
                        .requires(FIXED_PORT_DELETE),
                new Entry(FIXED_PORT_PAIR, R.string.fixed_port_pair, fixedPort,
                        R.id.settings_fixed_port_pair)
                        .describedBy(R.string.fixed_port_section_title, R.string.fixed_port_repair)
                        .requires(FIXED_PORT)
                        .satisfiedWhen(KeepADBPreferences::isFixedPortPaired)
                        .availableWhen(context -> !KeepADBPreferences.isFixedPortPaired(context)
                                || FixedPortResult.Reason.NEEDS_REPAIR.name()
                                        .equals(KeepADBFixedPort.lastReason(context))),
                new Entry("connection.fixed_port_activate", R.string.fixed_port_activate, fixedPort,
                        R.id.settings_fixed_port_activate)
                        .describedBy(R.string.fixed_port_section_title)
                        .requires(FIXED_PORT, FIXED_PORT_PAIR, WIFI_ADB)
                        .availableWhen(context -> !KeepADBFixedPort.isActive(context)
                                && !KeepADBFixedPort.isActivating()),
                new Entry(FIXED_PORT_DELETE, R.string.fixed_port_delete, fixedPort,
                        R.id.settings_fixed_port_delete)
                        .describedBy(R.string.fixed_port_section_title)
                        .satisfiedWhen(context -> !KeepADBFixedPort.portMayBeOpen(context))
                        .availableWhen(context -> KeepADBPreferences.isFixedPortEnabled(context)
                                || KeepADBPreferences.isFixedPortPaired(context)
                                || KeepADBFixedPort.portMayBeOpen(context)
                                || KeepADBFixedPort.isCleanupRequired(context)));
    }

    private static Topic keepAlive() {
        return new Topic("keep_alive", R.string.keep_alive_toggle,
                new Entry(KEEP_ALIVE, R.string.keep_alive_toggle, KeepADBSettingsCatalog::main,
                        R.id.keep_alive_toggle)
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
        return new Topic("protection", R.string.protection_title,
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
        return new Topic("timer", R.string.timer_action_open,
                new Entry("timer.start", R.string.timer_action_open, KeepADBSettingsCatalog::main,
                        R.id.timer_start)
                        .describedBy(TIMER_DURATIONS)
                        .requires(GRANT)
                        .availableWhen(context -> KeepADBTimer.status(context) == null
                                && isHomeUsable(context)),
                new Entry("timer.extend", R.string.notification_action_extend,
                        KeepADBSettingsCatalog::main, R.id.timer_extend)
                        .requires(GRANT)
                        .availableWhen(context -> {
                            KeepADBTimer.Status status = KeepADBTimer.status(context);
                            return status != null && status.canExtend() && isHomeUsable(context);
                        }),
                new Entry("timer.remove", R.string.timer_action_no_limit,
                        KeepADBSettingsCatalog::main, R.id.timer_no_limit)
                        .requires(GRANT)
                        .availableWhen(context -> KeepADBTimer.status(context) != null
                                && isHomeUsable(context)),
                new Entry("timer.default_duration", R.string.settings_timer_default_title,
                        settings(SettingsActivity.EXTRA_FOCUS_MISC),
                        R.id.settings_timer_default_row)
                        .describedBy(TIMER_DURATIONS));
    }

    /** Which of the three profiles is meant is the user's choice, so all lead to that choice. */
    private static Topic profiles() {
        return new Topic("profiles", R.string.settings_profiles_title,
                new Entry("profiles.configure", R.string.settings_profiles_title, settings(null),
                        R.id.settings_profiles_row)
                        .describedBy(R.string.profile_intro, R.string.profile_name_title,
                                R.string.profile_off_help, R.string.profile_delete),
                new Entry("profiles.tile", R.string.profile_add_tile, settings(null),
                        R.id.settings_profiles_row)
                        .describedBy(R.string.profile_intro),
                new Entry("profiles.fixed_port", R.string.profile_fixed_port_option, settings(null),
                        R.id.settings_profiles_row)
                        .describedBy(R.string.profile_fixed_port_confirm)
                        .requires(FIXED_PORT_PAIR));
    }

    private static Topic automation() {
        Page page = settings(SettingsActivity.EXTRA_FOCUS_AUTOMATION);
        return new Topic("automation", R.string.settings_automation_title,
                new Entry(AUTOMATION, R.string.settings_automation_toggle, page,
                        R.id.settings_automation_toggle)
                        .describedBy(R.string.settings_automation_subtext)
                        .satisfiedWhen(KeepADBPreferences::isAutomationEnabled),
                new Entry("automation.token", R.string.settings_automation_token_label, page,
                        R.id.settings_automation_token)
                        .describedBy(R.string.settings_automation_token_copy,
                                R.string.settings_automation_rejected_none)
                        .requires(AUTOMATION),
                new Entry("automation.new_token", R.string.settings_automation_token_regenerate,
                        page, R.id.settings_automation_token_regenerate)
                        .describedBy(R.string.settings_automation_token_label)
                        .requires(AUTOMATION),
                new Entry("automation.guide", R.string.settings_automation_docs, page,
                        R.id.settings_automation_docs)
                        .describedBy(R.string.settings_automation_subtext));
    }

    private static Topic webhook() {
        Page page = settings(SettingsActivity.EXTRA_FOCUS_WEBHOOK);
        Page vpnHint = settings(SettingsActivity.EXTRA_FOCUS_WEBHOOK_VPN_HINT);
        return new Topic("webhook", R.string.webhook_status_title,
                new Entry(WEBHOOK, R.string.settings_webhook_toggle, page,
                        R.id.settings_webhook_header_toggle)
                        .describedBy(R.string.settings_webhook_title,
                                R.string.settings_webhook_subtext)
                        .requires(WEBHOOK_URL)
                        .satisfiedWhen(KeepADBPreferences::isRegisterWebhookEnabled),
                new Entry(WEBHOOK_URL, R.string.settings_webhook_url_label, page,
                        R.id.settings_webhook_url)
                        .describedBy(R.string.settings_webhook_btn_save,
                                R.string.settings_webhook_btn_clear)
                        .satisfiedWhen(context -> WebhookUrlCodec.isValid(
                                KeepADBPreferences.getRegisterWebhookUrl(context))),
                new Entry("webhook.copy_url", R.string.webhook_copy_url_action,
                        KeepADBSettingsCatalog::main, R.id.webhook_url_copy)
                        .requires(WEBHOOK),
                new Entry("webhook.copy_endpoint", R.string.webhook_copy_endpoint_action,
                        KeepADBSettingsCatalog::main, R.id.webhook_endpoint_copy)
                        .requires(WEBHOOK)
                        .availableWhen(context -> KeepADBWebhookStatusText.copyableEndpoint(
                                WebhookReportPrefs.getWebhookLastReportedEndpoint(context)) != null
                                && !WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED.equals(
                                        WebhookReportPrefs.getWebhookLastReportStatus(context))),
                new Entry("webhook.periodic", R.string.settings_webhook_periodic_toggle, page,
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
                new Entry("webhook.vpn_battery", R.string.settings_webhook_vpn_battery_button,
                        vpnHint, R.id.settings_webhook_vpn_battery)
                        .describedBy(R.string.settings_webhook_vpn_hint)
                        .requires(WEBHOOK),
                new Entry("webhook.vpn_settings", R.string.settings_webhook_vpn_settings_button,
                        vpnHint, R.id.settings_webhook_vpn_settings)
                        .describedBy(R.string.settings_webhook_vpn_hint)
                        .requires(WEBHOOK));
    }

    private static Topic home() {
        return new Topic("home", 0,
                new Entry("home.setup_assistant", R.string.settings_onboarding_title, settings(null),
                        R.id.settings_onboarding_row)
                        .describedBy(R.string.onboarding_title));
    }

    private static Topic notifications() {
        return new Topic("notifications", R.string.notification_permission_panel_title,
                new Entry("notifications.persistent", R.string.settings_hide_notification_toggle,
                        settings(SettingsActivity.EXTRA_FOCUS_MISC),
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
        Page page = settings(SettingsActivity.EXTRA_FOCUS_PRIVACY);
        return new Topic("privacy", R.string.privacy_switches_title,
                new Entry("privacy.app", R.string.privacy_app_title, page, R.id.privacy_switch_app)
                        .describedBy(R.string.privacy_app_body),
                new Entry("privacy.notifications", R.string.privacy_notifications_title,
                        settings(SettingsActivity.EXTRA_FOCUS_DETAILS),
                        R.id.privacy_switch_notifications)
                        .describedBy(R.string.privacy_notifications_body),
                new Entry("privacy.lockscreen", R.string.privacy_lockscreen_title, page,
                        R.id.privacy_switch_lockscreen)
                        .describedBy(R.string.privacy_lockscreen_body),
                new Entry("privacy.widgets", R.string.privacy_widgets_title, page,
                        R.id.privacy_switch_widgets)
                        .describedBy(R.string.privacy_widgets_body));
    }

    private static Topic appearance() {
        return new Topic("appearance", 0,
                new Entry("appearance.theme", R.string.settings_theme_title,
                        settings(SettingsActivity.EXTRA_FOCUS_MISC), R.id.settings_theme_choice)
                        .describedBy(R.string.settings_theme_system, R.string.settings_theme_light,
                                R.string.settings_theme_dark),
                new Entry("appearance.language", R.string.settings_language_menu_label,
                        settings(null), R.id.btn_settings_language)
                        .describedBy(R.string.settings_language_dialog_title,
                                R.string.settings_language_system_default),
                new Entry("appearance.keep_display_on", R.string.settings_keep_display_on_toggle,
                        settings(SettingsActivity.EXTRA_FOCUS_MISC),
                        R.id.settings_keep_display_on_toggle)
                        .describedBy(R.string.settings_section_display,
                                R.string.settings_keep_display_on_subtext));
    }

    private static Topic diagnostics() {
        Page page = settings(SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS);
        return new Topic("diagnostics", R.string.settings_diagnostics_title,
                new Entry("diagnostics.export", R.string.settings_diagnostics_export, page,
                        R.id.settings_diagnostics_export)
                        .describedBy(R.string.settings_diagnostics_subtext),
                new Entry("diagnostics.muted_warnings", R.string.warnings_muted,
                        context -> new Intent(context, WarningsActivity.class)
                                .putExtra(WarningsActivity.EXTRA_MUTES, true),
                        R.id.warnings_content)
                        .describedBy(R.string.warnings_muted_hint, R.string.warnings_reset,
                                R.string.warnings_title),
                new Entry("diagnostics.backup_export", R.string.settings_backup_export,
                        settings(null), R.id.settings_backup_export)
                        .describedBy(R.string.settings_backup_title,
                                R.string.settings_backup_subtext),
                new Entry("diagnostics.backup_import", R.string.settings_backup_import,
                        settings(null), R.id.settings_backup_import)
                        .describedBy(R.string.settings_backup_title,
                                R.string.settings_backup_subtext),
                // Not EXTRA_SHOW_RESET: opening a result must not already ask to reset.
                new Entry("diagnostics.reset", R.string.settings_reset_app, page,
                        R.id.settings_reset_app)
                        .describedBy(R.string.reset_revoke_title));
    }

    private static Topic help() {
        Page page = settings(SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS);
        return new Topic("help", 0,
                new Entry("help.report_problem", R.string.settings_issue_report_button, page,
                        R.id.settings_issue_report)
                        .describedBy(R.string.feedback_type_bug, R.string.feedback_type_translation),
                new Entry("help.feedback", R.string.settings_general_feedback, page,
                        R.id.settings_general_feedback)
                        .describedBy(R.string.feedback_type, R.string.feedback_type_suggestion),
                new Entry("help.about", R.string.settings_section_version, settings(null),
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

    /** The Settings page, with the card of {@code focusExtra} open unless it is null. */
    private static Page settings(String focusExtra) {
        return context -> {
            Intent intent = new Intent(context, SettingsActivity.class);
            return focusExtra == null ? intent : intent.putExtra(focusExtra, true);
        };
    }

    /** A row of the assistant's permissions step, which finds and focuses its item by itself. */
    private static Entry permission(String id, int titleRes, String item) {
        return new Entry(id, titleRes, context -> OnboardingActivity
                .stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS)
                .putExtra(OnboardingActivity.EXTRA_FOCUS_ITEM, item), 0);
    }
}
