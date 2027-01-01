package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** #1441: the Help and feedback topic: the two feedback ways and what this app is. */
final class SettingsHelpPage extends SettingsPage {
    static final String WEBSITE_URL = "https://keepadb.roteson.de";

    /**
     * #698: the feedback report dialog (draft, preview, opt-in) and the diagnostics export, which
     * both build on the same report. It also binds the export button of the diagnostics page.
     */
    private final KeepADBDiagnosticsController diagnosticsController;
    private final KeepADBIdeaFeedbackDialog ideaDialog;

    SettingsHelpPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_help);
        diagnosticsController = new KeepADBDiagnosticsController(activity, activity::openWebLink);
        ideaDialog = new KeepADBIdeaFeedbackDialog(activity, activity::openWebLink);
        bindVersionInfo();
        TextView website = activity.findViewById(R.id.settings_website_link);
        website.setPaintFlags(website.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        website.setOnClickListener(v -> activity.openWebLink(WEBSITE_URL));
    }

    @Override
    void save(Bundle outState) {
        diagnosticsController.saveState(outState);
        ideaDialog.save(outState);
    }

    @Override
    void restore(Bundle savedState) {
        diagnosticsController.restore(savedState);
        ideaDialog.restore(savedState);
    }

    @Override
    void onLeft() {
        diagnosticsController.destroy();
        ideaDialog.close();
    }

    @Override
    void destroy() {
        onLeft();
    }

    void showContextReport(int hint) {
        diagnosticsController.showContextReport(hint);
    }

    AlertDialog getIssueReportDialog() {
        return diagnosticsController.getActiveIssueReportDialog();
    }

    private void bindVersionInfo() {
        TextView name = activity.findViewById(R.id.settings_version_name);
        TextView code = activity.findViewById(R.id.settings_version_code);
        try {
            PackageInfo info = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0);
            name.setText(activity.getString(R.string.settings_version_value, info.versionName));
            code.setText(activity.getString(R.string.settings_version_code_value,
                    info.getLongVersionCode()));
        } catch (PackageManager.NameNotFoundException exception) {
            name.setText(R.string.settings_version_unavailable);
            code.setText(R.string.settings_version_unavailable);
        }
        activity.findViewById(R.id.settings_version_debug_badge).setVisibility(
                KeepADBBuildFlags.isDebugBuild(activity) ? View.VISIBLE : View.GONE);
    }
}
