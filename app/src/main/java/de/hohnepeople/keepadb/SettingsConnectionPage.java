package de.hohnepeople.keepadb;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.ViewGroup;

import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/** #1441: the Connection topic: the grant, computers, their pairings and the fixed TCP port. */
final class SettingsConnectionPage extends SettingsPage {
    private static final String STATE_CONNECT_HELP = "settings_connect_help_showing";
    private final KeepADBValueRow grant;
    /** #952: how to connect a computer, as on Home; dismissed with the activity. */
    private AlertDialog connectHelp;
    private final KeepADBFixedPortSection fixedPortSection;
    private final KeepADBPairingTimeoutSection pairingSection;

    SettingsConnectionPage(SettingsActivity activity, ViewGroup container) {
        super(activity, container, R.layout.page_settings_connection);
        grant = addEntryRow(R.id.settings_connection_rows, "connection.grant");
        addEntryRow(R.id.settings_connection_rows, "connection.keep_grants");
        addRow(R.id.settings_connection_rows, activity.getString(R.string.connect_help_title),
                v -> showConnectHelp()).setId(R.id.settings_connect_help);
        fixedPortSection = new KeepADBFixedPortSection(activity); // #1069
        pairingSection = new KeepADBPairingTimeoutSection(activity); // #1120
    }

    @Override
    void refresh() {
        grant.setValue(activity.getString(KeepADB.hasPermission(activity)
                ? R.string.settings_value_granted : R.string.home_reason_permission));
        KeepADBConnectHelp.refresh(connectHelp); // #1066: the page may hide addresses again
        fixedPortSection.refresh();
        pairingSection.refresh();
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

    private void showConnectHelp() {
        if (connectHelp != null && connectHelp.isShowing()) return;
        AlertDialog help = KeepADBConnectHelp.show(activity);
        connectHelp = help;
        help.setOnDismissListener(d -> {
            if (connectHelp == d) connectHelp = null;
        });
    }

    @Override
    void save(Bundle outState) {
        outState.putBoolean(STATE_CONNECT_HELP, connectHelp != null && connectHelp.isShowing());
    }

    @Override
    void restore(Bundle savedState) {
        if (savedState.getBoolean(STATE_CONNECT_HELP, false)) showConnectHelp();
    }

    @Override
    void onLeft() {
        if (connectHelp != null) connectHelp.dismiss();
        connectHelp = null;
        fixedPortSection.destroy();
        pairingSection.destroy();
    }

    @Override
    void destroy() {
        onLeft();
    }

    AlertDialog getFixedPortDialog() {
        return fixedPortSection.getActiveDialog();
    }
}
