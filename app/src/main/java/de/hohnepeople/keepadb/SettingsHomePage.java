package de.hohnepeople.keepadb;

import android.widget.TextView;

/** #1441: the Home screen topic: the setup assistant, which changes what KeepADB is used for. */
final class SettingsHomePage extends SettingsPage {
    SettingsHomePage(SettingsActivity activity) {
        super(activity);
        // #761: the setup assistant, whole from the top row.
        activity.findViewById(R.id.settings_onboarding_row).setOnClickListener(v ->
                activity.startActivity(OnboardingActivity.fullIntent(activity)));
    }

    @Override
    void refresh() {
        ((TextView) activity.findViewById(R.id.settings_onboarding_summary)).setText(
                activity.getString(R.string.onboarding_settings_summary,
                        KeepADBForceNotice.levelLabel(activity),
                        activity.getString(KeepADBPreferences.isKeepAliveEnabled(activity)
                                ? R.string.onboarding_value_on : R.string.onboarding_value_off)));
    }
}
