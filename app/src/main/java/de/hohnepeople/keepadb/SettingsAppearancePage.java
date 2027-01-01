package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;

import de.hohnepeople.keepadb.ui.KeepADBChoiceGroup;
import de.hohnepeople.keepadb.ui.KeepADBThemeMode;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the Appearance topic: theme, language and the display while the app is open. */
final class SettingsAppearancePage extends SettingsPage {
    private static final String STATE_LANGUAGE_PICKER = "settings_language_picker";

    private final View languageButton;
    private final KeepADBValueRow languageRow;
    private final Switch keepDisplayOnToggle;
    /** #672: the language selection dialog, if showing. */
    private AlertDialog activeLanguageDialog;
    private Bundle restoredLanguageState;

    SettingsAppearancePage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_appearance);
        languageRow = addRow(R.id.settings_appearance_rows,
                activity.getString(R.string.settings_language_menu_label),
                v -> showLanguageDialog());
        languageRow.setId(R.id.settings_language_row);
        // #942: the header offers the language on every page, for a user who cannot read this one.
        languageButton = activity.findViewById(R.id.btn_settings_language);
        languageButton.setOnClickListener(v -> showLanguageDialog());
        keepDisplayOnToggle = activity.findViewById(R.id.settings_keep_display_on_toggle);
        keepDisplayOnToggle.setOnClickListener(v -> KeepADBPreferences.setKeepDisplayOnEnabled(
                activity, keepDisplayOnToggle.isChecked()));
        bindThemeChoice();
    }

    @Override
    void refresh() {
        String language = KeepADBLocaleHelper.getLanguageDisplayName(
                activity, KeepADBLocaleHelper.getSelectedLanguageTag(activity));
        languageRow.setValue(language);
        languageButton.setContentDescription(
                activity.getString(R.string.settings_language_accessibility, language));
        keepDisplayOnToggle.setChecked(KeepADBPreferences.isKeepDisplayOnEnabled(activity));
    }

    @Override
    void save(Bundle outState) {
        if (activeLanguageDialog != null && activeLanguageDialog.isShowing()) {
            outState.putBundle(STATE_LANGUAGE_PICKER,
                    KeepADBLanguagePicker.saveState(activeLanguageDialog, restoredLanguageState));
        }
    }

    @Override
    void restore(Bundle savedState) {
        Bundle state = savedState.getBundle(STATE_LANGUAGE_PICKER);
        if (state != null || savedState.getBoolean(SettingsActivity.STATE_LANGUAGE_SELECTION_SHOWING)) {
            showLanguageDialog(state);
        }
    }

    /** Also called when a link leaves another page: the header opens this dialog there. */
    @Override
    void onLeft() {
        if (activeLanguageDialog != null) activeLanguageDialog.dismiss();
        activeLanguageDialog = null;
        restoredLanguageState = null;
    }

    @Override
    void destroy() {
        onLeft();
    }

    private void showLanguageDialog() {
        showLanguageDialog(null);
    }

    private void showLanguageDialog(Bundle state) {
        if (activeLanguageDialog != null && activeLanguageDialog.isShowing()) return;
        AlertDialog picker = KeepADBLanguagePicker.create(activity, state);
        activeLanguageDialog = picker;
        restoredLanguageState = state;
        picker.setOnDismissListener(d -> {
            if (activeLanguageDialog == d) {
                activeLanguageDialog = null;
                restoredLanguageState = null;
            }
        });
        picker.show();
        if (state != null) KeepADBLanguagePicker.restorePosition(picker, state);
    }

    /** #1464: the look of the app; a choice applies at once. */
    private void bindThemeChoice() {
        KeepADBChoiceGroup choice = activity.findViewById(R.id.settings_theme_choice);
        choice.addChoice(R.id.theme_system, activity.getText(R.string.settings_theme_system));
        choice.addChoice(R.id.theme_light, activity.getText(R.string.settings_theme_light));
        choice.addChoice(R.id.theme_dark, activity.getText(R.string.settings_theme_dark));
        KeepADBThemeMode mode = KeepADBPreferences.getThemeMode(activity);
        choice.bind(mode == KeepADBThemeMode.LIGHT ? R.id.theme_light
                : mode == KeepADBThemeMode.DARK ? R.id.theme_dark : R.id.theme_system,
                id -> KeepADBTheme.select(activity, id == R.id.theme_light ? KeepADBThemeMode.LIGHT
                        : id == R.id.theme_dark ? KeepADBThemeMode.DARK : KeepADBThemeMode.SYSTEM));
    }
}
