package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.selfpair.FixedPortEngine;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;

/**
 * #1069: the "Fixed TCP port" card of the Settings page: the opt-in switch with the global risk
 * confirmation (three required boxes, plus the separate "All Wi-Fi networks" answer while that
 * level is set), the port field, the status, and the actions Activate, (Re-)pair and "Delete key
 * &amp; disable". The switch only follows a confirmed dialog; the port changes only while the
 * fixed port is off and closed.
 */
final class KeepADBFixedPortSection {
    private final Activity activity;
    private final Switch toggle;
    private final EditText portField;
    private final TextView status;
    private final Button activate;
    private final Button pair;
    private final Button delete;
    private final View deleteHint;
    private final Runnable listener = this::refresh;
    private AlertDialog activeDialog;

    KeepADBFixedPortSection(Activity activity) {
        this.activity = activity;
        toggle = activity.findViewById(R.id.settings_fixed_port_toggle);
        portField = activity.findViewById(R.id.settings_fixed_port_port);
        status = activity.findViewById(R.id.settings_fixed_port_status);
        activate = activity.findViewById(R.id.settings_fixed_port_activate);
        pair = activity.findViewById(R.id.settings_fixed_port_pair);
        delete = activity.findViewById(R.id.settings_fixed_port_delete);
        deleteHint = activity.findViewById(R.id.settings_fixed_port_delete_hint);
        portField.setHint(String.valueOf(FixedPortEngine.DEFAULT_PORT));
        portField.setText(String.valueOf(KeepADBPreferences.getFixedPort(activity)));

        toggle.setOnClickListener(v -> {
            if (toggle.isChecked()) {
                toggle.setChecked(false);
                requestEnable();
            } else {
                KeepADBFixedPort.disable(activity);
                refresh();
            }
        });
        activate.setOnClickListener(v -> {
            status.setText(R.string.fixed_port_status_working);
            KeepADBFixedPort.requestActivation(activity);
        });
        pair.setOnClickListener(v -> startPairing());
        delete.setOnClickListener(v -> showDeleteDialog());
    }

    void onResume() {
        KeepADBFixedPort.setListener(listener);
        KeepADBFixedPort.recheckWithoutKey(activity, "app_resume"); // #1089
        refresh();
    }

    void onPause() {
        KeepADBFixedPort.clearListener(listener);
    }

    void destroy() {
        if (activeDialog != null && activeDialog.isShowing()) activeDialog.dismiss();
        activeDialog = null;
    }

    AlertDialog getActiveDialog() {
        return activeDialog;
    }

    void refresh() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        boolean enabled = KeepADBPreferences.isFixedPortEnabled(activity);
        boolean paired = KeepADBPreferences.isFixedPortPaired(activity);
        boolean mayBeOpen = KeepADBFixedPort.portMayBeOpen(activity);
        boolean active = KeepADBFixedPort.isActive(activity);
        boolean needsRepair = FixedPortResult.Reason.NEEDS_REPAIR.name()
                .equals(KeepADBFixedPort.lastReason(activity));
        toggle.setChecked(enabled);
        portField.setEnabled(!enabled && !mayBeOpen);
        status.setText(statusText(enabled, paired, active));
        activate.setVisibility(enabled && paired && !active ? View.VISIBLE : View.GONE);
        pair.setVisibility(enabled && (!paired || needsRepair) ? View.VISIBLE : View.GONE);
        pair.setText(paired ? R.string.fixed_port_repair : R.string.fixed_port_pair);
        int deleteVisibility = enabled || paired || mayBeOpen
                || KeepADBFixedPort.isCleanupRequired(activity) ? View.VISIBLE : View.GONE;
        delete.setVisibility(deleteVisibility);
        deleteHint.setVisibility(deleteVisibility);
    }

    private String statusText(boolean enabled, boolean paired, boolean active) {
        if (KeepADBFixedPort.isTeardownFailed(activity)) {
            return activity.getString(R.string.fixed_port_teardown_failed_text,
                    KeepADBFixedPort.activePort(activity));
        }
        if (KeepADBFixedPort.isCleanupRequired(activity)) {
            return activity.getString(R.string.fixed_port_status_cleanup_required);
        }
        if (active) {
            return activity.getString(R.string.fixed_port_status_active,
                    KeepADBFixedPort.activePort(activity));
        }
        if (!enabled) return activity.getString(R.string.fixed_port_status_off);
        if (!paired) return activity.getString(R.string.fixed_port_status_needs_pairing);
        if (FixedPortResult.Status.ACTIVATION_FAILED.name()
                .equals(KeepADBFixedPort.lastStatus(activity))) {
            return activity.getString(R.string.fixed_port_status_not_active,
                    activity.getString(reasonText(KeepADBFixedPort.lastReason(activity))));
        }
        return activity.getString(R.string.fixed_port_status_ready);
    }

    static int reasonText(String reason) {
        if (reason == null) return R.string.fixed_port_reason_unreachable;
        switch (reason) {
            case "NEEDS_REPAIR":
                return R.string.fixed_port_reason_repair;
            case "REFUSED":
                return R.string.fixed_port_reason_refused;
            case "NOT_VERIFIED":
                return R.string.fixed_port_reason_not_verified;
            case KeepADBFixedPort.REASON_WIFI_ADB_OFF:
                return R.string.fixed_port_reason_wifi_adb_off;
            case KeepADBFixedPort.REASON_NETWORK:
                return R.string.fixed_port_reason_network;
            case KeepADBFixedPort.REASON_LOCKED:
                return R.string.fixed_port_reason_locked;
            case KeepADBFixedPort.REASON_NO_WATCHER:
                return R.string.fixed_port_reason_no_watcher;
            case KeepADBFixedPort.REASON_PERSISTENCE:
                return R.string.fixed_port_reason_persistence;
            case "NOT_ALLOWED":
            case KeepADBFixedPort.REASON_NOT_ENABLED:
                return R.string.fixed_port_reason_not_allowed;
            default:
                return R.string.fixed_port_reason_unreachable;
        }
    }

    /** The switch was tapped on: a valid port, then the confirmation once, then pairing. */
    void requestEnable() {
        if (KeepADBFixedPort.isDeletionPending()) {
            // A requested deletion comes first; enabling again waits until it is done.
            Toast.makeText(activity, R.string.fixed_port_status_working, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!KeepADBPreferences.setFixedPort(activity, portField.getText().toString().trim())) {
            portField.setError(activity.getString(R.string.fixed_port_port_invalid));
            return;
        }
        portField.setError(null);
        if (KeepADBPreferences.isFixedPortRiskConfirmed(activity)) {
            enable();
        } else {
            showRiskDialog();
        }
    }

    private void enable() {
        KeepADBPreferences.setFixedPortEnabled(activity, true);
        if (KeepADBPreferences.isFixedPortPaired(activity)) {
            status.setText(R.string.fixed_port_status_working);
            KeepADBFixedPort.requestActivation(activity);
        } else {
            startPairing();
        }
        refresh();
    }

    private void startPairing() {
        if (KeepADBFixedPort.isDeletionPending()) {
            Toast.makeText(activity, R.string.fixed_port_status_working, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!KeepADBService.isWifiConnected(activity)) {
            Toast.makeText(activity, R.string.selfpair_need_wifi, Toast.LENGTH_LONG).show();
            return;
        }
        if (!KeepADBSelfPairService.notificationsUsable(activity)) {
            Toast.makeText(activity, R.string.fixed_port_need_notifications, Toast.LENGTH_LONG).show();
            return;
        }
        KeepADBFixedPortPairService.start(activity);
        show(new AlertDialog.Builder(activity)
                .setTitle(R.string.fixed_port_title)
                .setMessage(activity.getString(R.string.selfpair_step_1) + "\n\n"
                        + activity.getString(R.string.selfpair_step_2) + "\n\n"
                        + activity.getString(R.string.selfpair_step_3))
                .setPositiveButton(R.string.selfpair_open_developer_options, (d, which) -> {
                    try {
                        activity.startActivity(new Intent(
                                android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        // The steps above say where to go.
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    /** The global risk confirmation (#1069): the approved warning and three required boxes. */
    private void showRiskDialog() {
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, padding / 2, padding, 0);
        TextView warning = new TextView(activity);
        warning.setText(R.string.fixed_port_warning);
        content.addView(warning);
        CheckBox unencrypted = checkBox(content, R.string.fixed_port_confirm_unencrypted);
        CheckBox key = checkBox(content, R.string.fixed_port_confirm_key);
        CheckBox trusted = checkBox(content, R.string.fixed_port_confirm_trusted);
        // The separate "All Wi-Fi networks" answer is optional and asked only while that level is set.
        CheckBox allWifi = KeepADBTrustedNetwork.isAllowlistMode(activity)
                ? null : checkBox(content, R.string.fixed_port_confirm_all_wifi);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.fixed_port_risk_title)
                .setView(scroll)
                .setPositiveButton(R.string.fixed_port_risk_confirm, (d, which) -> {
                    if (!unencrypted.isChecked() || !key.isChecked() || !trusted.isChecked()) return;
                    KeepADBPreferences.setFixedPortConfirmations(activity, true,
                            allWifi != null && allWifi.isChecked());
                    enable();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        Runnable update = () -> {
            Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (confirm != null) {
                confirm.setEnabled(unencrypted.isChecked() && key.isChecked() && trusted.isChecked());
            }
        };
        for (CheckBox box : new CheckBox[] {unencrypted, key, trusted}) {
            box.setOnCheckedChangeListener((b, checked) -> update.run());
        }
        show(dialog);
        update.run();
    }

    private CheckBox checkBox(LinearLayout parent, int textRes) {
        CheckBox box = new CheckBox(activity);
        box.setText(textRes);
        box.setMinHeight(Math.round(48 * activity.getResources().getDisplayMetrics().density));
        parent.addView(box);
        return box;
    }

    private void showDeleteDialog() {
        show(new AlertDialog.Builder(activity)
                .setTitle(R.string.fixed_port_delete_title)
                .setMessage(activity.getString(R.string.fixed_port_delete_message) + "\n\n"
                        + activity.getString(R.string.fixed_port_delete_hint))
                .setPositiveButton(R.string.fixed_port_delete, (d, which) -> {
                    status.setText(R.string.fixed_port_status_working);
                    KeepADBFixedPort.deleteKeyAndDisable(activity, this::refresh);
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
        dialog.show();
    }
}
