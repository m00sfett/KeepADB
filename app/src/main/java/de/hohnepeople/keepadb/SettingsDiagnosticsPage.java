package de.hohnepeople.keepadb;

import android.content.Intent;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;

/** #1441: the Diagnostics and Maintenance topic: state, muted warnings, backup and reset. */
final class SettingsDiagnosticsPage extends SettingsPage {
    private final KeepADBSettingsBackupController backupController;
    private final KeepADBResetDialog resetDialog;

    SettingsDiagnosticsPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_diagnostics);
        addEntryRow(R.id.settings_diagnostics_rows, "diagnostics.muted_warnings");
        resetDialog = new KeepADBResetDialog(activity);
        activity.findViewById(R.id.settings_reset_app).setOnClickListener(v -> resetDialog.show());
        backupController = new KeepADBSettingsBackupController(activity, activity::refresh,
                activity::onSettingsImported);
    }

    @Override
    void refresh() {
        KeepADBHomeStatus.Model status = HomeStatusController.current(activity);
        showStatus(status, activity.findViewById(R.id.settings_diagnostics_state),
                activity.findViewById(R.id.settings_diagnostics_reason));
    }

    @Override
    void onResume() {
        resetDialog.refresh();
    }

    @Override
    void save(Bundle outState) {
        backupController.saveState(outState);
        resetDialog.save(outState);
    }

    /**
     * #672: the reset dialog is only re-shown, its destructive action still runs solely from the
     * user's own confirm tap.
     */
    @Override
    void restore(Bundle savedState) {
        backupController.restore(savedState);
        resetDialog.restore(savedState);
    }

    @Override
    void onLeft() {
        backupController.leave();
        resetDialog.leave();
    }

    @Override
    void uncover(Intent link) {
        backupController.leave();
        // #1444: a repeated reset link keeps its own dialog.
        if (!link.hasExtra(SettingsActivity.EXTRA_SHOW_RESET)) resetDialog.leave();
    }

    @Override
    void destroy() {
        backupController.destroy();
        resetDialog.destroy();
    }

    void showReset() {
        resetDialog.show();
    }

    boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        return backupController.onActivityResult(requestCode, resultCode, data);
    }

    AlertDialog getResetDialog() {
        return resetDialog.getDialog();
    }

    AlertDialog getBackupDialog() {
        return backupController.getActiveDialog();
    }
}
