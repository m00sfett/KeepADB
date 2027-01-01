package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1443 (H-2): the current network and its trust in the Wifi-ADB group of Home, as on the
 * Protection page a tap opens. The name follows the privacy mode of the screen.
 */
final class HomeNetworkRow {
    private final Activity activity;
    private final TextView row;
    /** The shield the row shows; the same one is not built again on every refresh. */
    private int shownIcon;
    private int shownColor;

    HomeNetworkRow(Activity activity) {
        this.activity = activity;
        row = activity.findViewById(R.id.home_network_row);
        row.setOnClickListener(v -> activity.startActivity(ProtectionActivity.intent(activity)));
    }

    void render() {
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(activity);
        boolean fine = activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        // A readable BSSID proves an association, so the transport is only asked without one. Only
        // the connection is shown here, so location and background access play no part.
        KeepADBNetworkCardState.Snapshot state = KeepADBNetworkCardState.derive(
                KeepADBNetworkCardState.read(activity, identity,
                        identity.isKnown() || KeepADBService.isWifiConnected(activity), fine, true, true));
        int label;
        int icon;
        int color = R.color.ui_warn;
        switch (state.connection) {
            case ALLOWED_AP:
            case ALLOWED_NAME:
                label = R.string.networks_badge_trusted;
                icon = R.drawable.ic_shield_check;
                color = R.color.ui_green;
                break;
            case BLOCKED:
                label = R.string.network_badge_blocked;
                icon = R.drawable.ic_shield_cross;
                break;
            case NO_WIFI:
                label = R.string.network_status_no_wifi;
                icon = R.drawable.ic_shield;
                color = R.color.ui_mut;
                break;
            case UNREADABLE:
            case NOT_ALLOWED:
            default:
                label = state.connection == KeepADBNetworkCardState.Connection.UNREADABLE
                        ? R.string.network_status_unreadable : R.string.networks_badge_unknown;
                icon = R.drawable.ic_shield_question;
                if (state.mode == KeepADBNetworkCardState.Mode.ALL_WIFI) color = R.color.ui_mut;
                break;
        }
        String text = activity.getString(label);
        // A network blocked by its name may have no readable address.
        // Without Wi-Fi no name: some ROMs keep reporting the last SSID.
        if (state.connection != KeepADBNetworkCardState.Connection.NO_WIFI
                && (identity.isKnown() || !TextUtils.isEmpty(identity.displaySsid()))) {
            text = KeepADBNetworkDisplay.label(activity, identity.displaySsid(), identity.bssid, null)
                    + " · " + text;
        }
        if (!TextUtils.equals(row.getText(), text)) {
            row.setText(text);
            row.setContentDescription(activity.getString(R.string.networks_section_current) + ", " + text);
        }
        if (icon != shownIcon || color != shownColor) {
            row.setCompoundDrawablesRelative(KeepADBUiKit.icon(activity, icon, color, 21), null,
                    KeepADBUiKit.icon(activity, R.drawable.ic_chevron_right, R.color.ui_mut, 21), null);
            shownIcon = icon;
            shownColor = color;
        }
    }
}
