package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1443 (H-6): the rows below the shortcuts. "Pair a PC" opens the connect help and never says that
 * a computer is connected; the one-time hint that pairings expire (#1119) belongs to it.
 * Only show each row while its action has no shortcut.
 */
final class HomeMoreSection {
    private final Activity activity;
    private final TextView pairing;
    private final View pairingHintRow;
    private final TextView pairingHint;
    private final TextView diagnostics;

    HomeMoreSection(Activity activity, Runnable showConnectHelp) {
        this.activity = activity;
        pairing = row(R.id.connect_help, HomeShortcut.PAIR_PC);
        pairingHintRow = activity.findViewById(R.id.pairing_hint_row);
        pairingHint = activity.findViewById(R.id.pairing_hint);
        diagnostics = row(R.id.home_diagnostics, HomeShortcut.DIAGNOSTICS);
        pairing.setOnClickListener(v -> showConnectHelp.run());
        activity.findViewById(R.id.pairing_hint_dismiss).setOnClickListener(v -> {
            // Hiding the row clears both kinds of focus. Restore only what the button owned.
            boolean inputFocus = v.hasFocus();
            boolean screenReaderFocus = v.isAccessibilityFocused();
            KeepADBPairingTimeout.dismissHint(activity);
            pairingHintRow.setVisibility(View.GONE);
            View tile = activity.findViewById(R.id.home_shortcuts).findViewWithTag(HomeShortcut.PAIR_PC);
            View target = tile == null ? pairing : tile;
            if (inputFocus) target.requestFocus();
            if (screenReaderFocus) {
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        });
        diagnostics.setOnClickListener(v -> HomeShortcut.DIAGNOSTICS.command(activity, showConnectHelp).run());
    }

    private TextView row(int id, HomeShortcut action) {
        TextView row = activity.findViewById(id);
        row.setText(action.titleRes);
        row.setCompoundDrawablesRelative(KeepADBUiKit.icon(activity, action.iconRes, R.color.ui_mut, 21),
                null, KeepADBUiKit.icon(activity, R.drawable.ic_chevron_right, R.color.ui_mut, 21), null);
        return row;
    }

    /** @param endpointShown whether an address is on the screen; the pairing hint comes with it */
    void render(boolean endpointShown) {
        pairing.setVisibility(HomeShortcuts.contains(activity, HomeShortcut.PAIR_PC.id)
                ? View.GONE : View.VISIBLE);
        diagnostics.setVisibility(HomeShortcuts.contains(activity, HomeShortcut.DIAGNOSTICS.id)
                ? View.GONE : View.VISIBLE);
        // #1119: with an endpoint, while the timeout is on and the hint was never closed.
        Long timeout = KeepADBPairingTimeout.read(activity);
        boolean show = endpointShown && KeepADBPairingTimeout.expires(timeout)
                && !KeepADBPairingTimeout.isHintDismissed(activity);
        pairingHintRow.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            pairingHint.setText(activity.getString(R.string.pairing_timeout_status_after,
                    KeepADBPairingTimeout.duration(activity.getResources(), timeout)));
        }
    }
}
