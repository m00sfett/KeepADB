package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The card of the current network (#762, #767), split out of {@link NetworkListRenderer} (#1441):
 * no Wi-Fi, an unreadable network with its next step, or the network with its status and, while it
 * is undecided, the embedded decision (#766). The same card serves the list and the assistant.
 */
final class NetworkCurrentCard {
    private final Activity activity;
    private final NetworkListViews views;
    private final NetworkListDialogs dialogs;
    private final Runnable onChanged;

    NetworkCurrentCard(Activity activity, NetworkListViews views, NetworkListDialogs dialogs,
            Runnable onChanged) {
        this.activity = activity;
        this.views = views;
        this.dialogs = dialogs;
        this.onChanged = onChanged;
    }

    LinearLayout build(KeepADBNetworkList.Current current, KeepADBNetworkIdentity identity) {
        LinearLayout card = views.panel(R.drawable.bg_panel);
        views.setTopMargin(card, 8);

        switch (current.status) {
            case NO_WIFI:
                addNoWifi(card);
                break;
            case UNREADABLE:
                addUnreadable(card, identity);
                break;
            default:
                addReadableCurrent(card, current);
                break;
        }
        return card;
    }

    private void addNoWifi(LinearLayout card) {
        TextView title = views.condensed(activity.getString(R.string.network_status_no_wifi), 16,
                R.color.night_text);
        card.addView(title);
        card.addView(views.text(activity.getString(R.string.network_cause_no_wifi), 13, R.color.night_muted));
        card.addView(views.stackedButton(activity.getString(R.string.network_action_wifi_settings), false,
                v -> KeepADBNetworkActions.openWifiSettings(activity)));
        if (views.assistantMode()) addRecheck(card);
    }

    /** #767: the state changes outside this screen, so the assistant offers to read it again. */
    private void addRecheck(LinearLayout card) {
        card.addView(views.stackedButton(activity.getString(R.string.onboarding_recheck), false,
                v -> onChanged.run()));
    }

    private void addUnreadable(LinearLayout card, KeepADBNetworkIdentity identity) {
        boolean fine = activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        LocationManager location = activity.getSystemService(LocationManager.class);
        boolean locationOn = location == null || location.isLocationEnabled();
        KeepADBNetworkCardState.Snapshot state = KeepADBNetworkCardState.derive(
                KeepADBNetworkCardState.read(activity, identity, true, fine, locationOn,
                        KeepADBBackgroundLocation.isGranted(activity)));
        card.addView(views.titleLine(activity.getString(R.string.network_status_unreadable), false,
                views.badge(NetworkListViews.Badge.WARN, activity.getString(R.string.network_status_unreadable)), 16));
        TextView cause = views.text(unreadableCause(state), 13, R.color.night_text);
        cause.addOnAttachStateChangeListener(new CauseUpdater(cause, state));
        card.addView(cause);
        switch (state.action) {
            case GRANT_LOCATION:
                card.addView(views.stackedButton(activity.getString(
                        KeepADBNetworkCardText.action(state.action)), true,
                        v -> OnboardingPermissions.requestLocation(activity)));
                break;
            case OPEN_LOCATION_SETTINGS:
                card.addView(views.stackedButton(activity.getString(
                        KeepADBNetworkCardText.action(state.action)), true,
                        v -> KeepADBNetworkActions.openLocationSettings(activity)));
                break;
            case SET_UP_BACKGROUND:
                if (views.assistantMode()) {
                    // The identity is masked although everything is allowed: the lasting fix is
                    // the background grant, which only the app's system page can give.
                    card.addView(views.stackedButton(activity.getString(
                            KeepADBNetworkCardText.action(state.action)), true,
                            v -> KeepADBBackgroundLocation.openSettings(activity)));
                }
                break;
            default:
                // The background grant is set up in the Settings card; the cause text names it.
                break;
        }
        if (views.assistantMode()) addRecheck(card);
    }

    private String unreadableCause(KeepADBNetworkCardState.Snapshot state) {
        return activity.getString(KeepADBPreferences.isKeepAliveEnabled(activity)
                ? KeepADBNetworkCardText.cause(state.cause)
                : KeepADBNetworkCardText.causeWithoutKeepAlive(state));
    }

    /**
     * #1333: automation can switch Keep-Alive while the page is open. Only this line depends on
     * it, so only its text changes: a redraw would close an open dialog and drop what was typed.
     * Bound to the view, it ends with the next redraw, page change or the activity. The
     * preferences hold listeners weakly; the view keeps this one alive.
     */
    private final class CauseUpdater implements View.OnAttachStateChangeListener,
            SharedPreferences.OnSharedPreferenceChangeListener {
        private final TextView line;
        private final KeepADBNetworkCardState.Snapshot state;

        CauseUpdater(TextView line, KeepADBNetworkCardState.Snapshot state) {
            this.line = line;
            this.state = state;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            KeepADBPreferences.prefs(activity).registerOnSharedPreferenceChangeListener(this);
            update();
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            KeepADBPreferences.prefs(activity).unregisterOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            update();
        }

        /** Unrelated keys change nothing here, and an equal text is not announced again. */
        private void update() {
            String text = unreadableCause(state);
            if (!text.contentEquals(line.getText())) line.setText(text);
        }
    }

    private void addReadableCurrent(LinearLayout card, KeepADBNetworkList.Current current) {
        // #904: masked while the app privacy switch is on and the screen has no "Show".
        String name = KeepADBNetworkDisplay.ssid(views.shown(), current.ssid, null);
        KeepADBNetworkList.Row row = current.row;
        String bssidLine = views.bssidLine(current.bssid);

        card.addView(views.titleLine(name, false, views.statusBadge(current.status), 18));
        card.addView(views.monoLine(bssidLine));

        boolean decide = current.status == KeepADBNetworkList.Status.UNKNOWN
                || current.status == KeepADBNetworkList.Status.TRUSTED_BY_NAME
                || current.legacyOnly;
        if (KeepADBNetworkDisplay.hidden(views.shown()) && !decide) {
            // A decision view brings its own "Show"; a card without one needs this.
            card.addView(views.stackedButton(activity.getString(R.string.networks_hidden_show), false,
                    v -> {
                        KeepADBPrivacy.reveal(activity, views.scope());
                        onChanged.run();
                    }));
        }
        switch (current.status) {
            case BLOCKED:
                card.addView(views.text(views.reasonText(current.reason, current.ssid, row != null
                        && row.entry != null), 13, R.color.night_text));
                break;
            case TRUSTED_BY_NAME:
                card.addView(views.text(activity.getString(R.string.networks_current_trusted_name), 13,
                        R.color.night_text));
                break;
            case TRUSTED:
                card.addView(views.text(activity.getString(current.legacyOnly
                        ? R.string.networks_current_legacy : R.string.networks_current_trusted),
                        13, R.color.night_text));
                break;
            default:
                break;
        }

        if (decide) {
            // The question is the one of the notification dialog (#766), not a dialog of this list.
            NetworkDecisionView decision = new NetworkDecisionView(activity);
            decision.setPrivacyScope(views.scope());
            decision.setDecideLaterVisible(false);
            decision.bind(new KeepADBNetworkDecision.Pending(current.bssid, current.ssid),
                    new NetworkDecisionView.Listener() {
                        @Override
                        public void onDecided(KeepADBNetworkDecision.Outcome outcome) {
                            onChanged.run();
                        }

                        @Override
                        public void onDecideLater() {
                            // Hidden in this host; nothing to do.
                        }

                        @Override
                        public void onRevealed() {
                            // The card around the view shows the name and the address as well.
                            onChanged.run();
                        }
                    });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = views.dp(12);
            card.addView(decision, params);
        } else if (views.assistantMode()) {
            if (current.status == KeepADBNetworkList.Status.BLOCKED) {
                card.addView(views.stackedButton(activity.getString(R.string.onboarding_network_open_list),
                        false, v -> activity.startActivity(NetworkListActivity.intent(activity))));
            }
        } else if (row != null || (current.status == KeepADBNetworkList.Status.BLOCKED
                && current.ssid != null)) {
            card.addView(views.text(activity.getString(R.string.networks_tap_to_change), 12,
                    R.color.night_muted));
            // The clickable background has no padding of its own (the panel's 16 dp are lost when
            // it replaces the panel background), so give the content the same inset back (#791).
            card.setBackgroundResource(R.drawable.bg_card_clickable);
            card.setPadding(views.dp(16), views.dp(16), views.dp(16), views.dp(16));
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(v -> {
                if (row != null) {
                    dialogs.showAccessPointDialog(row);
                } else {
                    dialogs.showNameDialog(current.ssid, null);
                }
            });
            card.setContentDescription(views.describe(name, current.ssid, bssidLine,
                    views.statusLabel(current.status), current.status == KeepADBNetworkList.Status.BLOCKED
                            ? views.reasonText(current.reason, current.ssid, row != null && row.entry != null)
                            : null));
        }
    }
}
