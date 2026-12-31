package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;

/** #1441: the Diagnostics and Maintenance topic: muted warnings, the backup and the reset. */
final class SettingsDiagnosticsPage extends SettingsPage {
    private final KeepADBSettingsBackupController backupController;
    private final KeepADBResetDialog resetDialog;

    SettingsDiagnosticsPage(SettingsActivity activity, Runnable onImported) {
        super(activity);
        // #1047: registered once here, not on every onResume().
        activity.findViewById(R.id.settings_muted_warnings).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, WarningsActivity.class)
                        .putExtra(WarningsActivity.EXTRA_MUTES, true)));
        resetDialog = new KeepADBResetDialog(activity);
        activity.findViewById(R.id.settings_reset_app).setOnClickListener(v -> resetDialog.show());
        backupController = new KeepADBSettingsBackupController(activity, activity::refresh, onImported);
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
