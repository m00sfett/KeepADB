package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.KeepADBSelfPairService.Phase;
import de.hohnepeople.keepadb.selfpair.RevokeItem;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;

/**
 * The "Reset App" dialog of the Settings page. #1268: besides the app's data it offers to take back
 * what Android keeps after a reset, as far as it is active. #1469: nothing of that is preselected,
 * resetting the settings only is the default. The user ticks what goes; the work is
 * done by {@link KeepADBResetService}, whose state this dialog follows. Deleting only the app's
 * data stays possible in every state, and nothing is deleted without a tap that says so.
 */
final class KeepADBResetDialog {
    private static final String STATE_SHOWING = "settings_reset_app_showing";
    private static final String STATE_TICKED = "settings_reset_app_ticked";
    private static final String STATE_SHOW_COMPUTER_FALLBACK =
            "settings_reset_app_computer_fallback";

    private final Activity activity;
    private final Runnable observer = this::render;
    /** The user's choice while the dialog is open; {@code null} before the first one. */
    private Set<RevokeItem> ticked;
    private AlertDialog dialog;
    private LinearLayout content;
    /** Cancelled while at work: closes once nothing is left to report. */
    private boolean cancelling;
    /** #1308: keep showing the computer/USB fallback after a failure or a cancelled run. */
    private boolean showComputerFallback;
    /** In-memory flag: an active revocation run was seen while this dialog was open. */
    private boolean observedActiveRun;

    KeepADBResetDialog(Activity activity) {
        this.activity = activity;
    }

    void save(Bundle out) {
        out.putBoolean(STATE_SHOWING, dialog != null);
        if (dialog == null) return;
        ArrayList<String> names = new ArrayList<>();
        for (RevokeItem item : ticked) names.add(item.name());
        out.putStringArrayList(STATE_TICKED, names);
        out.putBoolean(STATE_SHOW_COMPUTER_FALLBACK, showComputerFallback);
    }

    /** Only shows the dialog again; every action still needs the user's own tap. */
    void restore(Bundle in) {
        if (!in.getBoolean(STATE_SHOWING, false)) return;
        ArrayList<String> names = in.getStringArrayList(STATE_TICKED);
        if (names != null) {
            ticked = EnumSet.noneOf(RevokeItem.class);
            for (RevokeItem item : RevokeItem.values()) {
                if (names.contains(item.name())) ticked.add(item);
            }
        }
        showComputerFallback = in.getBoolean(STATE_SHOW_COMPUTER_FALLBACK, false);
        show();
    }

    void show() {
        if (dialog != null) return;
        if (ticked == null) ticked = EnumSet.noneOf(RevokeItem.class);
        int side = KeepADBUiKit.dp(activity, 24);
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(side, 0, side, 0);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        // The buttons get their text and their action in render(): they must not close the dialog.
        AlertDialog created = new AlertDialog(activity) {
            /** Back. An OnCancelListener would only run after a deletion queued before it. */
            @Override
            public void cancel() {
                KeepADBResetDialog.this.cancel();
            }
        };
        created.setTitle(R.string.settings_reset_app_dialog_title);
        created.setView(scroll);
        button(created, AlertDialog.BUTTON_POSITIVE, R.string.settings_reset_app_confirm);
        button(created, AlertDialog.BUTTON_NEUTRAL, R.string.reset_action_app_only);
        button(created, AlertDialog.BUTTON_NEGATIVE, android.R.string.cancel);
        created.setCanceledOnTouchOutside(false);
        dialog = created;
        KeepADBTouchGuard.showGuarded(created);
        KeepADBTouchGuard.guard(created.getButton(AlertDialog.BUTTON_NEUTRAL));
        created.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> cancel());
        keepButtonsVisible(created);
        KeepADBResetService.observe(observer);
        render();
    }

    /** Android gives a long text the room of stacked buttons, unless their panel claims it. */
    private static void keepButtonsVisible(AlertDialog created) {
        View bar = (View) created.getButton(AlertDialog.BUTTON_NEGATIVE).getParent();
        View panel = (View) bar.getParent();
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int claim = Math.min(b - t, bar.getRootView().getHeight() / 2);
            if (claim != panel.getMinimumHeight()) panel.post(() -> panel.setMinimumHeight(claim));
        });
    }

    private void button(AlertDialog created, int which, int textRes) {
        created.setButton(which, activity.getString(textRes),
                (DialogInterface.OnClickListener) null);
    }

    /** With the activity: a run goes on and is shown again by the next instance. */
    void destroy() {
        KeepADBResetService.stopObserving(observer);
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    /** Its page was left: like Cancel, but a run goes on and is shown again with its choice. */
    void leave() {
        if (KeepADBResetService.status().isActive()) {
            destroy();
            cancelling = false;
        } else {
            close();
        }
    }

    /** Back from Android's settings: the state may have changed there. */
    void refresh() {
        if (dialog != null) render();
    }

    AlertDialog getDialog() {
        return dialog;
    }

    private void close() {
        destroy();
        ticked = null;
        cancelling = false;
        showComputerFallback = false;
        observedActiveRun = false;
    }

    /** At work, the first tap waits for what the attempt still has to report. */
    private void cancel() {
        cancelling = KeepADBResetService.cancel();
        if (!cancelling) close();
    }

    private void render() {
        if (dialog == null) return;
        KeepADBResetService.Status status = KeepADBResetService.status();
        if (cancelling && status.phase == Phase.IDLE) {
            close();
            return;
        }
        if (status.isActive()) {
            observedActiveRun = !status.port;
        } else if (observedActiveRun && status.phase == Phase.IDLE) {
            observedActiveRun = false;
            showComputerFallback = true;
        }
        if (status.phase == Phase.FAILED) {
            observedActiveRun = false;
            showComputerFallback = !status.left.isEmpty();
        }
        content.removeAllViews();
        if (status.phase == Phase.WORKING) {
            statusLine(KeepADBResetService.text(status));
            buttons(0, null, false);
        } else if (status.isActive()) {
            renderPairing(status);
        } else {
            renderChoice(status);
        }
    }

    /** The pairing steps, as in the setup assistant, with the state below them. */
    private void renderPairing(KeepADBResetService.Status status) {
        body(R.string.selfpair_step_1);
        content.addView(OnboardingActionSteps.button(activity,
                activity.getString(R.string.selfpair_open_developer_options), true,
                v -> KeepADBConnectHelp.openDeveloperOptions(activity)));
        body(R.string.selfpair_step_2);
        body(R.string.selfpair_step_3);
        statusLine(KeepADBResetService.text(status));
        if (status.phase == Phase.FAILED) {
            content.addView(KeepADBContextReport.action(activity, KeepADBContextReport.RESET));
            stillActive(status);
            Set<RevokeItem> fallbackItems = !status.left.isEmpty()
                    ? status.left : currentChosen();
            addComputerFallback(content, fallbackItems);
        }
        buttons(0, null, status.phase == Phase.FAILED);
    }

    private void renderChoice(KeepADBResetService.Status status) {
        Set<RevokeItem> offered = KeepADBReset.revocable(activity);
        boolean on = !Boolean.FALSE.equals(KeepADB.isEnabledOrNull(activity, "reset"));
        boolean failed = status.phase == Phase.FAILED;
        if (portStaysOpen(status)) {
            content.addView(OnboardingActionSteps.body(activity, activity.getString(
                    R.string.fixed_port_teardown_failed_text, KeepADBFixedPort.activePort(activity))));
            body(R.string.reset_port_open);
            content.addView(KeepADBContextReport.action(activity, KeepADBContextReport.PORT));
            stays(content, offered);
            buttons(R.string.reset_action_app_only, this::resetAppData, false);
            return;
        }
        if (failed && status.left.isEmpty() && !status.port) {
            body(R.string.reset_data_kept);
        } else if (failed && !status.port) {
            statusLine(KeepADBResetService.text(status));
            stillActive(status);
        } else {
            body(R.string.settings_reset_app_dialog_message);
        }
        if ((failed && (!status.left.isEmpty() || status.port))
                || (!failed && showComputerFallback)) {
            content.addView(KeepADBContextReport.action(activity, status.port
                    ? KeepADBContextReport.PORT : KeepADBContextReport.RESET));
        }
        if (offered.isEmpty() && !on) {
            stays(content, offered);
            buttons(R.string.settings_reset_app_confirm, this::plainReset, false);
            return;
        }
        TextView title = OnboardingActionSteps.label(activity,
                activity.getString(R.string.reset_revoke_title));
        title.setAccessibilityHeading(true);
        content.addView(title);
        LinearLayout plan = new LinearLayout(activity);
        plan.setOrientation(LinearLayout.VERTICAL);
        for (RevokeItem item : offered) checkBox(item, () -> renderPlan(status, offered, plan));
        if (on) offered.add(RevokeItem.WIFI_ADB_OFF);
        checkBox(RevokeItem.WIFI_ADB_OFF, () -> renderPlan(status, offered, plan));
        content.addView(plan);
        renderPlan(status, offered, plan);
    }

    /** Below the boxes: how the ticked items are taken back, and the buttons for it. */
    private void renderPlan(KeepADBResetService.Status status, Set<RevokeItem> offered,
            LinearLayout plan) {
        plan.removeAllViews();
        Set<RevokeItem> chosen = EnumSet.copyOf(offered);
        chosen.retainAll(ticked);
        boolean pending = offered.contains(RevokeItem.WIFI_ADB_OFF)
                && KeepADBSelfPairCleanup.resetOffPending(activity);
        if (pending) chosen.add(RevokeItem.WIFI_ADB_OFF);
        Set<RevokeItem> kept = EnumSet.copyOf(offered);
        kept.removeAll(chosen);
        stays(plan, kept);
        CheckBox off = content.findViewWithTag(RevokeItem.WIFI_ADB_OFF);
        // A pending cleanup is not a permanent selection for a later pairing attempt.
        off.setEnabled(false);
        off.setChecked(pending || ticked.contains(RevokeItem.WIFI_ADB_OFF));
        off.setEnabled(!pending && (!chosen.isEmpty() || offered.contains(RevokeItem.WIFI_ADB_OFF)));
        if (chosen.isEmpty()) {
            buttons(R.string.settings_reset_app_confirm, this::plainReset, false);
            return;
        }
        if (!KeepADBResetService.needsAdb(activity, chosen)) {
            buttons(R.string.settings_reset_app_confirm, () -> start(false, chosen), true);
            return;
        }
        boolean failed = status.phase == Phase.FAILED;
        // A key that may be there but was never confirmed is not used.
        boolean pair = KeepADBResetKey.fingerprint(activity) == null
                || failed && status.failure == SelfPairSession.Failure.KEY_REFUSED;
        plan.addView(OnboardingActionSteps.body(activity, activity.getString(
                pair ? R.string.reset_key_missing : R.string.reset_key_ready)));
        if (!pair && !offered.contains(RevokeItem.WIFI_ADB_OFF)) {
            off.setEnabled(false);
            off.setChecked(true);
        }
        if (pair) {
            plan.addView(commands(chosen));
            addWebUsbHint(plan, chosen);
        } else if (failed || showComputerFallback) {
            if (failed) {
                plan.addView(OnboardingActionSteps.button(activity,
                        activity.getString(R.string.reset_action_pair), false,
                        v -> start(true, chosen)));
            }
            addComputerFallback(plan, chosen);
        }
        buttons(pair ? R.string.reset_action_pair
                        : failed ? R.string.home_action_retry : R.string.settings_reset_app_confirm,
                () -> start(pair, chosen), true);
    }

    /** {@code chosen}: exactly what the user saw ticked, whatever Android says by now. */
    private void start(boolean pairing, Set<RevokeItem> chosen) {
        if (pairing && !KeepADBSelfPairService.notificationsUsable(activity)) {
            toast(R.string.fixed_port_need_notifications);
            return;
        }
        Set<RevokeItem> items = EnumSet.copyOf(chosen);
        if (ticked.contains(RevokeItem.WIFI_ADB_OFF)) items.add(RevokeItem.WIFI_ADB_OFF);
        if (KeepADBResetService.needsAdb(activity, items)
                && !KeepADBService.isWifiConnected(activity)) {
            toast(R.string.selfpair_need_wifi);
            return;
        }
        boolean implicitOff = !ticked.contains(RevokeItem.WIFI_ADB_OFF)
                && items.remove(RevokeItem.WIFI_ADB_OFF);
        boolean cleanupOnly = implicitOff && items.isEmpty();
        if (cleanupOnly) items.add(RevokeItem.WIFI_ADB_OFF);
        KeepADBResetService.start(activity, items, pairing, cleanupOnly);
    }

    /** "Reset" with nothing to take back, unless a ticked item became active meanwhile. */
    private void plainReset() {
        if (KeepADBSelfPairCleanup.resetOffPending(activity)
                && !Boolean.FALSE.equals(KeepADB.isEnabledOrNull(activity, "reset"))) {
            render();
            return;
        }
        if (KeepADBReset.remaining(activity, ticked).isEmpty()) {
            resetAppData();
        } else {
            render();
        }
    }

    /** Closing just failed, and nothing has closed or opened the port since. */
    private boolean portStaysOpen(KeepADBResetService.Status status) {
        return status.phase == Phase.FAILED && status.port
                && KeepADBFixedPort.isTeardownFailed(activity)
                && !KeepADBFixedPort.isActivating();
    }

    /**
     * #1293: a fixed port that may be open is closed first. Only if that has just failed and the
     * dialog says so, the same tap deletes the data nevertheless.
     */
    private void resetAppData() {
        cancelling = false; // an explicit choice; if Android refuses it, the dialog stays (#1294)
        boolean closePort = KeepADBFixedPort.blocksReset(activity)
                && !portStaysOpen(KeepADBResetService.status());
        KeepADBResetService.cancel();
        if (closePort) {
            KeepADBResetService.start(activity, EnumSet.noneOf(RevokeItem.class), false);
            return;
        }
        if (KeepADBReset.clearAppData(activity)) {
            close();
        } else {
            render(); // Android refused: still open, nothing is gone.
        }
    }

    /** {@code positive} 0: only Cancel, and "App data only" if {@code appOnly}. */
    private void buttons(int positive, Runnable action, boolean appOnly) {
        Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ((View) confirm.getParent().getParent()).setMinimumHeight(0); // measured afresh
        confirm.setVisibility(positive == 0 ? View.GONE : View.VISIBLE);
        if (positive != 0) confirm.setText(positive);
        confirm.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        Button data = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        data.setVisibility(appOnly ? View.VISIBLE : View.GONE);
        data.setOnClickListener(appOnly ? v -> resetAppData() : null);
    }

    private void checkBox(RevokeItem item, Runnable onChanged) {
        CheckBox box = new CheckBox(activity);
        box.setText(label(item));
        box.setTag(item);
        box.setSaveEnabled(false);
        box.setTextColor(activity.getColor(R.color.ui_ink));
        box.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        box.setMinHeight(KeepADBUiKit.dp(activity, 48));
        box.setChecked(ticked.contains(item));
        box.setOnCheckedChangeListener((view, checked) -> {
            if (!view.isEnabled()) return; // Rendering mandatory cleanup.
            boolean hadAccess = ticked.contains(RevokeItem.SYSTEM_PERMISSION)
                    || ticked.contains(RevokeItem.BATTERY);
            if (checked) {
                ticked.add(item);
            } else {
                ticked.remove(item);
            }
            boolean hasAccess = ticked.contains(RevokeItem.SYSTEM_PERMISSION)
                    || ticked.contains(RevokeItem.BATTERY);
            // Off before: a run may need Wifi-ADB switched on, so it goes off again afterwards.
            // Only the first and last access item move it: the user's own choice stays.
            if (item != RevokeItem.WIFI_ADB_OFF
                    && Boolean.FALSE.equals(KeepADB.isEnabledOrNull(activity, "reset"))) {
                if (!hadAccess && hasAccess) {
                    ticked.add(RevokeItem.WIFI_ADB_OFF);
                } else if (hadAccess && !hasAccess) {
                    ticked.remove(RevokeItem.WIFI_ADB_OFF);
                }
            }
            onChanged.run();
        });
        content.addView(box, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private static int label(RevokeItem item) {
        switch (item) {
            case SYSTEM_PERMISSION:
                return R.string.onboarding_perm_system_title;
            case BATTERY:
                return R.string.reset_item_battery;
            default:
                return R.string.reset_item_wifi_adb_off;
        }
    }

    /** #1469: what the reset leaves, named before the user confirms. */
    private void stays(LinearLayout container, Set<RevokeItem> kept) {
        StringBuilder text = new StringBuilder(activity.getString(R.string.reset_stays_title));
        for (RevokeItem item : kept) {
            if (item != RevokeItem.WIFI_ADB_OFF) {
                text.append("\n• ").append(activity.getString(label(item)));
            }
        }
        text.append("\n• ").append(activity.getString(R.string.reset_stays_pairings));
        container.addView(OnboardingActionSteps.body(activity, text.toString()));
    }

    /** After a failure: nothing was deleted, and what is still active. */
    private void stillActive(KeepADBResetService.Status status) {
        StringBuilder names = new StringBuilder();
        for (RevokeItem item : status.left) {
            names.append("\n• ").append(item == RevokeItem.WIFI_ADB_OFF
                    ? "Wifi-ADB" : activity.getString(label(item)));
        }
        content.addView(OnboardingActionSteps.body(activity,
                activity.getString(R.string.reset_nothing_deleted) + names));
    }

    /** Currently ticked items that are still active on the device. */
    private Set<RevokeItem> currentChosen() {
        Set<RevokeItem> offered = KeepADBReset.revocable(activity);
        if (!Boolean.FALSE.equals(KeepADB.isEnabledOrNull(activity, "reset"))) {
            offered.add(RevokeItem.WIFI_ADB_OFF);
        }
        if (ticked != null) offered.retainAll(ticked);
        if (KeepADBSelfPairCleanup.resetOffPending(activity)) offered.add(RevokeItem.WIFI_ADB_OFF);
        return offered;
    }

    /** #1308: USB/Wifi-ADB commands and WebUSB pointer when on-device revocation failed or stopped. */
    private void addComputerFallback(LinearLayout container, Set<RevokeItem> items) {
        if (items.isEmpty()) return;
        container.addView(OnboardingActionSteps.body(activity,
                activity.getString(R.string.reset_computer_fallback)));
        container.addView(commands(items));
        addWebUsbHint(container, items);
    }

    private void addWebUsbHint(LinearLayout container, Set<RevokeItem> items) {
        if (!items.contains(RevokeItem.SYSTEM_PERMISSION) && !items.contains(RevokeItem.BATTERY)) {
            return;
        }
        TextView hint = OnboardingActionSteps.body(activity,
                activity.getString(R.string.reset_webusb_hint));
        hint.setTextIsSelectable(true);
        container.addView(hint);
    }

    /** The commands for a computer, for whoever resets only the app's data. */
    private TextView commands(Set<RevokeItem> chosen) {
        StringBuilder text = new StringBuilder();
        if (chosen.contains(RevokeItem.SYSTEM_PERMISSION)) {
            text.append("adb shell pm revoke --user ").append(KeepADB.userId())
                    .append(' ').append(activity.getPackageName())
                    .append(" android.permission.WRITE_SECURE_SETTINGS");
        }
        if (chosen.contains(RevokeItem.BATTERY)) {
            if (text.length() > 0) text.append("\n\n");
            text.append("adb shell cmd deviceidle whitelist -").append(activity.getPackageName());
        }
        if (chosen.contains(RevokeItem.WIFI_ADB_OFF)) {
            // Last: over Wifi-ADB it ends the connection.
            if (text.length() > 0) text.append("\n\n");
            text.append("adb shell settings put global adb_wifi_enabled 0");
        }
        TextView view = OnboardingActionSteps.text(activity, text.toString(), 13,
                R.color.ui_acc, 4);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextDirection(View.TEXT_DIRECTION_LTR);
        view.setTextIsSelectable(!TelevisionUi.isTelevision(activity));
        return view;
    }

    private void body(int textRes) {
        content.addView(OnboardingActionSteps.body(activity, activity.getString(textRes)));
    }

    private void statusLine(int textRes) {
        TextView state = OnboardingActionSteps.label(activity, activity.getString(textRes));
        state.setTextColor(activity.getColor(R.color.ui_acc));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(state);
    }

    private void toast(int textRes) {
        Toast.makeText(activity, textRes, Toast.LENGTH_LONG).show();
    }
}
