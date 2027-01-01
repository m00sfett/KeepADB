package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

/**
 * #998: the "Automation" card of the Settings page: the opt-in switch with its risk dialog (Q13),
 * the masked token with reveal, copy and regenerate (Q6, Q12), the rejection counter (Q7) and the
 * link to the setup guide (Q8). The token is shown only after a tap and is hidden again whenever
 * the screen is left.
 */
final class KeepADBAutomationSection {
    static final String DOCS_URL =
            "https://github.com/m00sfett/KeepADB/blob/master/docs/automation.md";
    private static final String MASK = "••••••••••••••••";

    interface LinkOpener {
        void open(String url);
    }

    private final Activity activity;
    private final Runnable onChanged;
    private final Switch toggle;
    private final View details;
    private final TextView tokenText;
    private final Button revealButton;
    private final TextView rejectedText;
    private boolean revealed;
    private final Runnable rejectionListener = this::refresh;
    private AlertDialog activeDialog;

    KeepADBAutomationSection(Activity activity, LinkOpener links, Runnable onChanged) {
        this.activity = activity;
        this.onChanged = onChanged;
        toggle = activity.findViewById(R.id.settings_automation_toggle);
        KeepADBTouchGuard.guard(toggle);
        details = activity.findViewById(R.id.settings_automation_details);
        tokenText = activity.findViewById(R.id.settings_automation_token);
        revealButton = activity.findViewById(R.id.settings_automation_token_reveal);
        rejectedText = activity.findViewById(R.id.settings_automation_rejected);

        toggle.setOnClickListener(v -> {
            if (toggle.isChecked()) {
                // The switch only follows a confirmed dialog.
                toggle.setChecked(false);
                showEnableDialog();
            } else {
                KeepADBAutomation.disable(activity);
                revealed = false;
                refresh();
                onChanged.run();
            }
        });
        revealButton.setOnClickListener(v -> {
            revealed = !revealed;
            refresh();
        });
        activity.findViewById(R.id.settings_automation_token_copy).setOnClickListener(v -> {
            String token = KeepADBPreferences.getAutomationToken(activity);
            if (token == null) return;
            KeepADBClipboard.copy(activity, activity.getString(R.string.settings_automation_token_label),
                    token, true, R.string.settings_automation_token_copied);
        });
        activity.findViewById(R.id.settings_automation_token_regenerate)
                .setOnClickListener(v -> showRegenerateDialog());
        activity.findViewById(R.id.settings_automation_docs)
                .setOnClickListener(v -> links.open(DOCS_URL));
    }

    void refresh() {
        boolean enabled = KeepADBAutomation.isEnabled(activity);
        toggle.setChecked(enabled);
        details.setVisibility(enabled ? View.VISIBLE : View.GONE);
        String token = KeepADBPreferences.getAutomationToken(activity);
        boolean show = enabled && revealed && token != null;
        tokenText.setText(show ? token : MASK);
        // #1183: keep the raw automation token out of contentDescription and Recents snapshots.
        tokenText.setContentDescription(
                activity.getString(R.string.settings_automation_token_label));
        KeepADBPrivacy.setSensitiveRevealActive(activity, show);
        revealButton.setText(show ? R.string.settings_automation_token_hide
                : R.string.settings_automation_token_show);
        long[] rejections = KeepADBAutomation.rejectionsForDisplay(activity);
        int count = (int) rejections[0];
        long lastAt = rejections[1];
        rejectedText.setText(count <= 0 || lastAt <= 0
                ? activity.getString(R.string.settings_automation_rejected_none)
                : activity.getString(R.string.settings_automation_rejected, count,
                        DateUtils.formatDateTime(activity, lastAt,
                                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME)));
    }

    /** #1146: the rejection counter follows new rejections while the page is in front. */
    void onResume() {
        KeepADBAutomation.flushRejections(activity);
        KeepADBAutomation.setRejectionListener(rejectionListener);
        refresh();
    }

    /** Leaving the screen hides the token again, also in the recents thumbnail. */
    void onPause() {
        KeepADBAutomation.clearRejectionListener(rejectionListener);
        hideToken();
    }

    void hideToken() {
        if (!revealed) return;
        revealed = false;
        refresh();
    }

    void destroy() {
        if (activeDialog != null && activeDialog.isShowing()) activeDialog.dismiss();
        activeDialog = null;
    }

    AlertDialog getActiveDialog() {
        return activeDialog;
    }

    private void showEnableDialog() {
        show(new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_automation_dialog_title)
                .setMessage(R.string.settings_automation_dialog_message)
                .setPositiveButton(R.string.settings_automation_dialog_confirm, (d, which) -> {
                    KeepADBAutomation.enable(activity);
                    refresh();
                    onChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    private void showRegenerateDialog() {
        show(new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_automation_regenerate_title)
                .setMessage(R.string.settings_automation_regenerate_message)
                .setPositiveButton(R.string.settings_automation_regenerate_confirm, (d, which) -> {
                    KeepADBAutomation.regenerateToken(activity);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    private void show(AlertDialog dialog) {
        destroy();
        activeDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        KeepADBTouchGuard.showGuarded(dialog);
    }
}
