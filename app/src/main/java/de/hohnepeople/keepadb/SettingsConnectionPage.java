package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.view.View;

/** #1441: the Connection topic: the missing grant, computer pairings and the fixed TCP port. */
final class SettingsConnectionPage extends SettingsPage {
    private final View permissionPanel;
    private final KeepADBFixedPortSection fixedPortSection;
    private final KeepADBPairingTimeoutSection pairingSection;

    SettingsConnectionPage(SettingsActivity activity) {
        super(activity);
        permissionPanel = activity.findViewById(R.id.settings_permission_panel);
        fixedPortSection = new KeepADBFixedPortSection(activity); // #1069
        pairingSection = new KeepADBPairingTimeoutSection(activity); // #1120
    }

    @Override
    void refresh() {
        permissionPanel.setVisibility(KeepADB.hasPermission(activity) ? View.GONE : View.VISIBLE);
        fixedPortSection.refresh();
    }

    @Override
    void onResume() {
        fixedPortSection.onResume();
        pairingSection.onResume();
    }

    @Override
    void onPause() {
        fixedPortSection.onPause();
        pairingSection.onPause();
    }

    @Override
    void destroy() {
        fixedPortSection.destroy();
        pairingSection.destroy();
    }

    AlertDialog getFixedPortDialog() {
        return fixedPortSection.getActiveDialog();
    }
}
