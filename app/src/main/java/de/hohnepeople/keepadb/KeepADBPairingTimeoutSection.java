package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * #1120: the "Computer pairings" card of the Settings page. The state line always shows the real
 * system value; the switch "Keep pairings without a time limit" is on exactly while the system
 * value is 0, whoever wrote it. Turning it on needs the risk dialog every time (two required
 * boxes, no remembered confirmation); turning it off puts the previous value back.
 */
final class KeepADBPairingTimeoutSection {
    private final Activity activity;
    private final Switch toggle;
    private final TextView status;
    private AlertDialog activeDialog;
    /** Follows outside changes (developer options, adb) while the page is in front. */
    private final android.database.ContentObserver observer =
            new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    refresh();
                    KeepADBWarningState.observe(activity);
                }
            };

    KeepADBPairingTimeoutSection(Activity activity) {
        this.activity = activity;
        toggle = activity.findViewById(R.id.settings_pairing_toggle);
        status = activity.findViewById(R.id.settings_pairing_status);
        toggle.setOnClickListener(v -> {
            if (toggle.isChecked()) {
                toggle.setChecked(false);
                showRiskDialog();
            } else {
                if (!KeepADBPairingTimeout.restore(activity)) failed();
                refresh();
            }
            // Record every transition (also the nonzero one in between) so a dismissal of the
            // earlier episode cannot hide the warning of the next one.
            KeepADBWarningState.observe(activity);
        });
        activity.findViewById(R.id.settings_pairing_open_developer).setOnClickListener(
                v -> KeepADBConnectHelp.openDeveloperOptions(activity));
    }

    void refresh() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        KeepADBPairingTimeout.reconcile(activity);
        status.setText(KeepADBPairingTimeout.status(activity));
        toggle.setChecked(KeepADBPairingTimeout.isOff(activity));
        // Without the system permission nothing can be written; the state line still reads.
        toggle.setEnabled(KeepADB.hasPermission(activity)
                && KeepADBPairingTimeout.read(activity) != null);
    }

    void onResume() {
        // shortcut: the observer rereads the value, so an outside nonzero-then-zero sequence that
        // completes before a callback runs (or while the page is not in front) looks like
        // KeepADB's own 0 and keeps the remembered value. Android reports no writer, and counting
        // notifications misattributes queued ones (review #1120). The effect is bounded: a later
        // switch-off restores KeepADB's remembered positive value instead of 7 days, never 0.
        activity.getContentResolver().registerContentObserver(
                android.provider.Settings.Global.getUriFor(KeepADBPairingTimeout.SETTING), false, observer);
        refresh();
    }

    void onPause() {
        activity.getContentResolver().unregisterContentObserver(observer);
    }

    void destroy() {
        if (activeDialog != null && activeDialog.isShowing()) activeDialog.dismiss();
        activeDialog = null;
    }

    private void showRiskDialog() {
        int padding = KeepADBUiKit.dp(activity, 24);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, KeepADBUiKit.dp(activity, 8), padding, 0);
        TextView warning = new TextView(activity);
        warning.setText(R.string.pairing_timeout_warning);
        warning.setLineSpacing(KeepADBUiKit.dp(activity, 3), 1f);
        content.addView(warning);
        CheckBox access = checkBox(content, R.string.pairing_timeout_confirm_access);
        CheckBox revoke = checkBox(content, R.string.pairing_timeout_confirm_revoke);
        // The revocation lives in the developer options: a text link here, so the dialog keeps
        // two buttons (three long ones stack vertically) and stays open while the user looks.
        Button developer = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        developer.setText(R.string.selfpair_open_developer_options);
        developer.setAllCaps(false);
        developer.setTextColor(activity.getColor(R.color.text_yellow));
        developer.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        developer.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        developer.setMinHeight(KeepADBUiKit.dp(activity, 48));
        developer.setPaddingRelative(0, 0, KeepADBUiKit.dp(activity, 16), 0);
        developer.setOnClickListener(v -> KeepADBConnectHelp.openDeveloperOptions(activity));
        LinearLayout.LayoutParams link = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        link.topMargin = KeepADBUiKit.dp(activity, 4);
        content.addView(developer, link);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.pairing_timeout_risk_title)
                .setView(scroll)
                .setPositiveButton(R.string.fixed_port_risk_confirm, (d, which) -> {
                    if (!access.isChecked() || !revoke.isChecked()) return;
                    if (!KeepADBPairingTimeout.turnOff(activity)) failed();
                    refresh();
                    KeepADBWarningState.observe(activity);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        Runnable update = () -> {
            Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (confirm != null) confirm.setEnabled(access.isChecked() && revoke.isChecked());
        };
        access.setOnCheckedChangeListener((b, checked) -> update.run());
        revoke.setOnCheckedChangeListener((b, checked) -> update.run());
        destroy();
        activeDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeDialog == d) activeDialog = null;
        });
        KeepADBTouchGuard.showGuarded(dialog);
        update.run();
    }

    private CheckBox checkBox(LinearLayout parent, int textRes) {
        CheckBox box = new CheckBox(activity);
        box.setText(textRes);
        box.setSaveEnabled(false);
        box.setChecked(false);
        box.setMinHeight(KeepADBUiKit.dp(activity, 48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = KeepADBUiKit.dp(activity, 8);
        parent.addView(box, params);
        return box;
    }

    private void failed() {
        Toast.makeText(activity, R.string.pairing_timeout_write_failed, Toast.LENGTH_LONG).show();
    }
}
