package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;

/** The "connect a computer" dialog of the setup assistant and its live endpoint. */
final class OnboardingConnectHelp {
    private final Activity activity;
    private AlertDialog dialog;
    private boolean followingEndpoint;
    /** #1186: kept so stopFollowing() clears only its own listener. */
    private KeepADBEndpointCoordinator.EndpointListener endpointListener;

    OnboardingConnectHelp(Activity activity) {
        this.activity = activity;
    }

    boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    /** #1066: the screen may hide addresses again; the open help must follow. */
    void onResume() {
        KeepADBConnectHelp.refresh(dialog);
        follow();
    }

    void onDestroy() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    /** #952: how to connect a new computer, from the last page; the dialog survives a rotation. */
    void show() {
        if (dialog != null && dialog.isShowing()) return;
        android.app.AlertDialog help = KeepADBConnectHelp.show(activity);
        dialog = help;
        help.setOnDismissListener(d -> {
            if (dialog == d) dialog = null;
            stopFollowing();
        });
        follow();
    }

    /**
     * #1081: while the help is open in front, a replaced or lost endpoint updates its connect
     * command, as on the home screen. The coordinator has one listener slot; the home screen takes
     * it on its own resume and gives it back on pause.
     */
    void follow() {
        if (dialog == null || followingEndpoint) return;
        followingEndpoint = true;
        endpointListener = new KeepADBEndpointCoordinator.EndpointListener() {
                    @Override
                    public void onEndpoint(String host, int port) {
                        KeepADBEndpointCoordinator.postToMain(
                                () -> KeepADBConnectHelp.refresh(dialog));
                    }

                    @Override
                    public void onUnavailable() {
                        KeepADBEndpointCoordinator.postToMain(
                                () -> KeepADBConnectHelp.refresh(dialog));
                    }
                };
        KeepADBEndpointCoordinator.setEndpointListener(endpointListener);
    }

    void stopFollowing() {
        if (!followingEndpoint) return;
        followingEndpoint = false;
        KeepADBEndpointCoordinator.clearEndpointListener(endpointListener);
    }
}
