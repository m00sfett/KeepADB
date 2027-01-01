package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.pm.PackageManager;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import de.hohnepeople.keepadb.ui.KeepADBThemeMode;

/**
 * #1441: the current value of each topic in {@link KeepADBSettingsCatalog}: what the user looks for
 * first, in one short line. Reads the stored state only.
 */
final class KeepADBSettingsValues {
    private KeepADBSettingsValues() {}

    static String connectionValue(Context context) {
        if (!KeepADB.hasPermission(context)) return context.getString(R.string.home_reason_permission);
        if (KeepADBFixedPort.isActive(context)) {
            return context.getString(R.string.settings_value_fixed_port,
                    KeepADBFixedPort.activePort(context));
        }
        return context.getString(KeepADBPairingTimeout.isOff(context)
                ? R.string.pairing_timeout_status_never : R.string.settings_value_granted);
    }

    static String keepAliveValue(Context context) {
        if (KeepADBForceMode.isActive(context)) return context.getString(R.string.force_section_title);
        String value = onOrOff(context, KeepADBPreferences.isKeepAliveEnabled(context));
        if (KeepADB.getState(context) != KeepADB.State.OFF_KEEP_ALIVE_WAITING) return value;
        return value + " · " + context.getString(KeepADBTimerSection.waitingReason(
                KeepADBService.isWifiConnected(context), KeepAliveWaitingDetail.resolve(context)));
    }

    static String timerValue(Context context) {
        KeepADBTimer.Status timer = KeepADBTimer.status(context);
        return timer == null
                ? context.getString(R.string.settings_value_timer_default, KeepADBTimerText.duration(
                        context, KeepADBPreferences.getTimerDefaultDuration(context)))
                : context.getString(R.string.timer_status_running,
                        KeepADBForceMode.formatEnd(context, timer.endsAtWallMs),
                        KeepADBTimerText.remaining(context, timer.remainingMs));
    }

    static String profilesValue(Context context) {
        return context.getString(R.string.settings_profiles_summary,
                KeepADBProfiles.configuredCount(context), KeepADBProfiles.SLOTS);
    }

    static String automationValue(Context context) {
        return onOrOff(context, KeepADBPreferences.isAutomationEnabled(context));
    }

    static String webhookValue(Context context) {
        if (!WebhookUrlCodec.isValid(KeepADBPreferences.getRegisterWebhookUrl(context))) {
            return context.getString(R.string.overview_delivery_unconfigured);
        }
        return KeepADBPreferences.isRegisterWebhookEnabled(context)
                ? KeepADBWebhookStatusText.headerStatus(context) : onOrOff(context, false);
    }

    static String homeValue(Context context) {
        List<HomeShortcut> selected = HomeShortcuts.selected(context);
        return selected.isEmpty() ? context.getString(R.string.home_shortcuts_none)
                : selected.stream().map(shortcut -> context.getString(shortcut.titleRes))
                        .collect(Collectors.joining(" · "));
    }

    static String notificationsValue(Context context) {
        return OnboardingPermissions.isNotificationMissing(context)
                ? context.getString(R.string.settings_value_not_allowed)
                : persistentNotification(context);
    }

    /** Android shows the notification of the Keep-Alive service whatever the user chose. */
    static String persistentNotification(Context context) {
        return onOrOff(context, KeepADBPreferences.isKeepAliveEnabled(context)
                || !KeepADBPreferences.isNotificationHidden(context));
    }

    static String privacyValue(Context context) {
        boolean[] switches = {KeepADBPreferences.isAppPrivacyEnabled(context),
                KeepADBPreferences.isNotificationPrivacyEnabled(context),
                KeepADBPreferences.isLockScreenPrivacyEnabled(context),
                KeepADBPreferences.isWidgetPrivacyEnabled(context)};
        int on = 0;
        for (boolean enabled : switches) if (enabled) on++;
        return context.getString(R.string.settings_value_privacy, on, switches.length);
    }

    static String appearanceValue(Context context) {
        KeepADBThemeMode mode = KeepADBPreferences.getThemeMode(context);
        return context.getString(mode == KeepADBThemeMode.LIGHT ? R.string.settings_theme_light
                : mode == KeepADBThemeMode.DARK ? R.string.settings_theme_dark
                : R.string.settings_theme_system) + " · " + KeepADBLocaleHelper.getLanguageDisplayName(
                        context, KeepADBLocaleHelper.getSelectedLanguageTag(context));
    }

    static String diagnosticsValue(Context context) {
        return context.getString(HomeStatusController.current(context).stateRes);
    }

    static String helpValue(Context context) {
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
