package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Button;
import android.widget.LinearLayout;


/** #1441: the Help and feedback topic: the two feedback ways and what this app is. */
final class SettingsHelpPage extends SettingsPage {
    static final String WEBSITE_URL = "https://keepadb.roteson.de";

    /**
     * #698: the feedback report dialog (draft, preview, opt-in) and the diagnostics export, which
     * both build on the same report. It also binds the export button of the diagnostics page.
     */
    private final KeepADBDiagnosticsController diagnosticsController;
    private final KeepADBIdeaFeedbackDialog ideaDialog;
    private final LinearLayout[] examples = new LinearLayout[3];
    private final Button[] headings = new Button[3];
    private static final String[] REASONS = {KeepADBContextReport.SELF_PAIR,
            KeepADBContextReport.RESET, KeepADBContextReport.PORT};
    private static final int[] TITLES = {R.string.troubleshooting_pairing,
            R.string.troubleshooting_reset, R.string.troubleshooting_port};
    private static final int[] IDS = {R.id.troubleshooting_pairing,
            R.id.troubleshooting_reset, R.id.troubleshooting_port};
    private static final int[] TIPS = {R.string.selfpair_step_2, R.string.reset_webusb_hint,
            R.string.fixed_port_teardown_failed_text_hidden};

    SettingsHelpPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_help);
        diagnosticsController = new KeepADBDiagnosticsController(activity, activity::openWebLink);
        ideaDialog = new KeepADBIdeaFeedbackDialog(activity, activity::openWebLink);
        bindTroubleshooting();
        bindVersionInfo();
        TextView website = activity.findViewById(R.id.settings_website_link);
        website.setPaintFlags(website.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        website.setOnClickListener(v -> activity.openWebLink(WEBSITE_URL));
    }

    @Override
    void save(Bundle outState) {
        for (int i = 0; i < examples.length; i++) {
            outState.putBoolean("troubleshooting_" + REASONS[i],
                    examples[i].getVisibility() == View.VISIBLE);
        }
        diagnosticsController.saveState(outState);
        ideaDialog.save(outState);
    }

    @Override
    void restore(Bundle savedState) {
        for (int i = 0; i < examples.length; i++) {
            setExpanded(i, savedState.getBoolean("troubleshooting_" + REASONS[i]));
        }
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

    private void bindTroubleshooting() {
        LinearLayout panel = activity.findViewById(R.id.settings_troubleshooting);
        TextView title = OnboardingActionSteps.label(activity,
                activity.getString(R.string.troubleshooting_title));
        title.setAccessibilityHeading(true);
        panel.addView(title);
        for (int i = 0; i < REASONS.length; i++) {
            final int index = i;
            Button heading = OnboardingActionSteps.button(activity,
                    activity.getString(TITLES[i]), false,
                    v -> setExpanded(index, examples[index].getVisibility() != View.VISIBLE));
            heading.setId(IDS[i]);
            heading.setTag("troubleshoot:" + REASONS[i]);
            heading.setSaveEnabled(false);
            panel.addView(heading);
            headings[i] = heading;
            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            body.addView(OnboardingActionSteps.body(activity, activity.getString(TIPS[i])));
            View report = OnboardingActionSteps.button(activity,
                    activity.getString(R.string.settings_issue_report_button), false,
                    v -> showContextReport(KeepADBContextReport.hint(REASONS[index])));
            report.setTag("troubleshoot-report:" + REASONS[i]);
            body.addView(report);
            panel.addView(body);
            examples[i] = body;
            setExpanded(i, false);
        }
    }

    private void setExpanded(int index, boolean expanded) {
        examples[index].setVisibility(expanded ? View.VISIBLE : View.GONE);
        headings[index].setText((expanded ? "▾ " : "▸ ") + activity.getString(TITLES[index]));
        headings[index].setStateDescription(activity.getString(expanded
                ? R.string.card_state_expanded : R.string.card_state_collapsed));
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
