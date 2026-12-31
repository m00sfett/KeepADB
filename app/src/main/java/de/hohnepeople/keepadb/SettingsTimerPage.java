package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.view.ViewGroup;
import android.widget.TextView;

/** #1441: the Timer topic: start, the running session and the preselected duration (#1000). */
final class SettingsTimerPage extends SettingsPage {
    private final KeepADBTimerSection section;
    private final Runnable stateListener;
    /** #1047: the default-duration choice, dismissed with the activity so it cannot leak. */
    private AlertDialog activeDefaultDialog;

    SettingsTimerPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_timer);
        section = new KeepADBTimerSection(activity, activity::refresh);
        stateListener = activity::refresh;
        activity.findViewById(R.id.settings_timer_default_row)
                .setOnClickListener(v -> showDefaultChoice());
    }

    @Override
    void refresh() {
        KeepADB.State state = KeepADB.getState(activity);
        boolean configured = state != KeepADB.State.PERMISSION_MISSING;
        section.render(configured,
                configured && Boolean.TRUE.equals(KeepADB.isEnabledOrNull(activity, "app")),
                state == KeepADB.State.OFF_KEEP_ALIVE_WAITING);
        renderDefault();
    }

    /** As on Home: end an expired timer before drawing, then follow it and its time left. */
    @Override
    void onResume() {
        KeepADBTimer.finishIfExpired(activity);
        KeepADBTimer.setStateListener(stateListener);
        section.resume();
    }

    @Override
    void onPause() {
        KeepADBTimer.clearStateListener(stateListener);
        section.pause();
    }

    @Override
    void onLeft() {
        section.dismissChoice(); // #1220
        dismissDefaultChoice();
    }

    @Override
    void destroy() {
        onLeft();
    }

    private void dismissDefaultChoice() {
        if (activeDefaultDialog != null) activeDefaultDialog.dismiss();
        activeDefaultDialog = null;
    }

    /** #1000: the stored default duration as the row's value. */
    private void renderDefault() {
        ((TextView) activity.findViewById(R.id.settings_timer_default_value)).setText(
                KeepADBTimerText.duration(activity,
                        KeepADBPreferences.getTimerDefaultDuration(activity)));
    }

    /**
     * #1000: the same durations as on the home screen; the choice is what the launcher shortcut
     * starts (#1032: the home row always asks).
     */
    private void showDefaultChoice() {
        KeepADBTimer.Duration current = KeepADBPreferences.getTimerDefaultDuration(activity);
        dismissDefaultChoice();
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_timer_default_title)
                .setSingleChoiceItems(KeepADBTimerText.durations(activity), current.ordinal(),
                        (d, which) -> {
                            d.dismiss();
                            KeepADBPreferences.setTimerDefaultDuration(activity,
                                    KeepADBTimer.Duration.values()[which]);
                            renderDefault();
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOwnerActivity(activity);
        activeDefaultDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeDefaultDialog == d) activeDefaultDialog = null;
        });
        dialog.show();
    }

    AlertDialog getActiveDefaultDialog() {
        return activeDefaultDialog;
    }
}
