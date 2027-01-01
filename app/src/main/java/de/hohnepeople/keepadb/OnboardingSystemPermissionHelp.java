package de.hohnepeople.keepadb;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import de.hohnepeople.keepadb.selfpair.OptionalGrant;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;

/**
 * #1051: the three ways to the system permission in the setup assistant's permissions step
 * (#961, #962), split out of {@link OnboardingPermissionsStep}: KeepADB grants it to itself on this
 * phone (primary, with its progress and result), the WebUSB setup page in a computer's browser,
 * and the adb command line over USB. Holds the fold and self-pairing state of the row and saves it
 * with the step; the step owns the row and redraws through {@link #render}.
 */
final class OnboardingSystemPermissionHelp {
    /** #961/#962: the browser-based setup way, first alternative below on-device pairing. */
    private boolean browserOpen;
    private boolean browserAutoOpenedForFailure;
    /** #961/#962: the manual USB command-line way, second alternative below browser setup. */
    private boolean computerOpen;
    /** #962: "Grant on this phone" was tapped and waits for the notification permission. */
    private boolean selfPairPending;
    private boolean selfPairNeedsNotifications;
    private boolean selfPairNeedsWifi;
    private static final String STATE_SELF_PAIR_PENDING =
            "onboarding_perm_self_pair_pending";
    private static final String STATE_BROWSER_OPEN =
            "onboarding_perm_browser_open";
    private static final String STATE_BROWSER_AUTO_OPENED =
            "onboarding_perm_browser_auto_opened";
    private static final String STATE_COMPUTER_OPEN =
            "onboarding_perm_computer_open";
    private static final String STATE_SELF_PAIR_NEEDS_NOTIFICATIONS =
            "onboarding_perm_self_pair_needs_notifications";
    private static final String STATE_SELF_PAIR_NEEDS_WIFI =
            "onboarding_perm_self_pair_needs_wifi";

    private boolean moreOpen;
    /** #1133: the run offered again to restore missing optional items; folded by default. */
    private boolean restoreOpen;
    private static final String STATE_RESTORE_OPEN = "onboarding_perm_self_pair_restore_open";
    /** The restore run's start button, enabled only while an item is ticked. */
    private android.widget.Button restoreButton;
    /**
     * #1123: the optional items ticked for the next run. Kept with the screen only, never in
     * preferences, so every new visit starts unticked.
     */
    private final Set<OptionalGrant> ticked = EnumSet.noneOf(OptionalGrant.class);
    private static final String STATE_OPTIONAL = "onboarding_perm_self_pair_optional";
    /** #1268: keep the pairing key for a later reset; like {@link #ticked}, never remembered. */
    private boolean keepKey;
    private static final String STATE_KEEP_KEY = "onboarding_perm_self_pair_keep_key";
    private android.app.AlertDialog timeoutDialog;
    /** Set by {@link #restore}: the next build is a recreation, not a new visit. */
    private boolean keepTicked;

    /** #1467: the items a purpose needs; null offers all of them. */
    private Set<String> only;

    private final Runnable render;
    private Activity host;

    OnboardingSystemPermissionHelp(Runnable render) {
        this.render = render;
    }

    void limitTo(Set<String> items) {
        only = items;
    }

    /**
     * The activity the step was built in; set before the first row is drawn. Called on every
     * visit of the step: a new visit starts unticked (#1126 review), a recreation keeps the
     * choice, and so does a return from Android's settings (that only redraws).
     */
    void attach(Activity activity) {
        host = activity;
        if (!keepTicked) {
            ticked.clear();
            keepKey = false;
        }
        keepTicked = false;
    }

    void destroy() {
        if (timeoutDialog != null) timeoutDialog.dismiss();
        timeoutDialog = null;
    }

    void save(Bundle out) {
        out.putBoolean(STATE_SELF_PAIR_PENDING, selfPairPending);
        out.putBoolean(STATE_BROWSER_OPEN, browserOpen);
        out.putBoolean(STATE_BROWSER_AUTO_OPENED, browserAutoOpenedForFailure);
        out.putBoolean(STATE_COMPUTER_OPEN, computerOpen);
        out.putBoolean(STATE_SELF_PAIR_NEEDS_NOTIFICATIONS, selfPairNeedsNotifications);
        out.putBoolean(STATE_SELF_PAIR_NEEDS_WIFI, selfPairNeedsWifi);
        out.putBoolean(STATE_RESTORE_OPEN, restoreOpen);
        ArrayList<String> names = new ArrayList<>();
        for (OptionalGrant grant : ticked) names.add(grant.name());
        out.putStringArrayList(STATE_OPTIONAL, names);
        out.putBoolean(STATE_KEEP_KEY, keepKey);
    }

    void restore(Bundle in) {
        selfPairPending = in.getBoolean(STATE_SELF_PAIR_PENDING, false);
        browserOpen = in.getBoolean(STATE_BROWSER_OPEN, false);
        browserAutoOpenedForFailure = in.getBoolean(STATE_BROWSER_AUTO_OPENED, false);
        computerOpen = in.getBoolean(STATE_COMPUTER_OPEN, false);
        selfPairNeedsNotifications = in.getBoolean(STATE_SELF_PAIR_NEEDS_NOTIFICATIONS, false);
        selfPairNeedsWifi = in.getBoolean(STATE_SELF_PAIR_NEEDS_WIFI, false);
        restoreOpen = in.getBoolean(STATE_RESTORE_OPEN, false);
        ticked.clear();
        ticked.addAll(KeepADBSelfPairService.parseOptional(in.getStringArrayList(STATE_OPTIONAL)));
        keepKey = in.getBoolean(STATE_KEEP_KEY, false);
        keepTicked = true;
    }

    /**
     * #962: back from the notification permission (dialog or settings) while "Grant on this
     * phone" waits for it: start now, or, still without it, close this way and open the browser
     * setup instead. Does nothing when no start is waiting. The step redraws afterwards.
     */
    void continuePendingStart() {
        if (!selfPairPending) return;
        if (KeepADBSelfPairService.notificationsUsable(host)) {
            startSelfPair();
        } else {
            selfPairPending = false;
            selfPairNeedsNotifications = true;
            browserOpen = true;
        }
    }

    /**
     * Three ways to the system permission (#961, #962): KeepADB grants it to itself on this
     * phone (primary), or via the WebUSB setup page in a computer's browser, or manually over
     * USB with the adb command line. Browser setup opens by itself when on-device pairing
     * cannot work.
     */
    void addTo(LinearLayout row) {
        restoreButton = null;
        KeepADBSelfPairService.Status selfPair = KeepADBSelfPairService.status();
        if (selfPair.phase == KeepADBSelfPairService.Phase.FAILED) {
            if (!browserAutoOpenedForFailure) {
                browserOpen = true;
                browserAutoOpenedForFailure = true;
            }
        } else {
            browserAutoOpenedForFailure = false;
        }
        if (selfPair.isActive()) {
            addSelfPairProgress(row, selfPair);
        } else {
            row.addView(OnboardingActionSteps.body(host, host.getString(R.string.selfpair_intro)));
            addRemovableNotes(row, selfPair);
            addOptionalChecklist(row, true);
            addKeepKeyChoice(row);
            addStartBlockers(row);
            row.addView(OnboardingActionSteps.button(host, host.getString(R.string.selfpair_start_button), false,
                    v -> startSelfPair()));
        }
        row.addView(foldToggle(R.string.onboarding_perm_browser_toggle,
                browserOpen, v -> {
                    browserOpen = !browserOpen;
                    render.run();
                }));
        if (browserOpen) addBrowserHelp(row);
        row.addView(foldToggle(R.string.selfpair_computer_toggle,
                computerOpen, v -> {
                    computerOpen = !computerOpen;
                    render.run();
                }));
        if (computerOpen) addComputerHelp(row);
    }

    /**
     * #1133: the permission is there. The last run's result and, while an optional item is
     * missing, the same run again (folded) to restore it with one pairing code; while that run
     * goes on, its progress.
     */
    void addGranted(LinearLayout row) {
        restoreButton = null;
        KeepADBSelfPairService.Status status = KeepADBSelfPairService.status();
        if (status.isActive()) {
            addSelfPairProgress(row, status);
            return;
        }
        addResult(row);
        addKeptKeyNotes(row);
        if (!offersLocation() && !offersBackground() && !offersBattery()) return;
        row.addView(foldToggle(R.string.selfpair_restore_toggle, restoreOpen,
                v -> {
                    restoreOpen = !restoreOpen;
                    render.run();
                }));
        if (!restoreOpen) return;
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.selfpair_restore_intro)));
        addOptionalChecklist(row, false);
        addKeepKeyChoice(row);
        addStartBlockers(row);
        restoreButton = OnboardingActionSteps.button(host,
                host.getString(R.string.selfpair_restore_button), false, v -> startSelfPair());
        updateRestoreButton();
        row.addView(restoreButton);
    }

    /**
     * #1268: the pairing key is discarded unless the user ticks this. A stored key stays until it
     * is deleted in the settings, so there is nothing to choose while there is one.
     */
    private void addKeepKeyChoice(LinearLayout row) {
        if (KeepADBResetKey.isStored(host)) return;
        checkItem(row, R.string.selfpair_keep_key, R.string.selfpair_keep_key_why, keepKey,
                (box, checked) -> {
                    keepKey = checked;
                    updateRestoreButton();
                });
    }

    /**
     * #1268: which entry the kept key has under paired devices and, while Android's time limit
     * applies, that the pairing expires, with the way to keep all pairings.
     */
    private void addKeptKeyNotes(LinearLayout row) {
        String fingerprint = KeepADBResetKey.fingerprint(host);
        if (fingerprint == null) return;
        row.addView(OnboardingActionSteps.muted(host,
                host.getString(R.string.reset_key_stored, fingerprint)));
        Long limit = KeepADBPairingTimeout.read(host);
        if (!KeepADBPairingTimeout.expires(limit)) return;
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.reset_key_expires,
                KeepADBPairingTimeout.duration(host.getResources(), limit))));
        row.addView(OnboardingActionSteps.button(host,
                host.getString(R.string.pairing_timeout_toggle), false, v -> {
                    destroy();
                    timeoutDialog = KeepADBPairingTimeoutSection.showRiskDialog(host, render);
                }));
    }

    /** Why the last tap on start did not start: no Wi-Fi, or no notifications for the code. */
    private void addStartBlockers(LinearLayout row) {
        if (selfPairNeedsWifi) {
            row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_need_wifi)));
        }
        if (selfPairNeedsNotifications) {
            row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_need_notifications)));
        }
    }

    /** What the user does in Android's settings, and where the run stands. */
    private void addSelfPairProgress(LinearLayout row, KeepADBSelfPairService.Status status) {
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.selfpair_step_1)));
        row.addView(OnboardingActionSteps.button(host, host.getString(R.string.selfpair_open_developer_options), false,
                v -> openDeveloperOptions()));
        row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_developer_options_hint)));
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.selfpair_step_2)));
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.selfpair_step_3)));
        TextView state = OnboardingActionSteps.label(host, host.getString(KeepADBSelfPairService.text(status.phase)));
        state.setTextColor(host.getColor(R.color.text_yellow));
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(state);
        if (status.phase == KeepADBSelfPairService.Phase.FAILED
                || status.phase == KeepADBSelfPairService.Phase.NO_DIALOG) {
            row.addView(KeepADBContextReport.action(host, KeepADBContextReport.SELF_PAIR));
        }
        addRemovableNotes(row, status);
        row.addView(OnboardingActionSteps.button(host, host.getString(android.R.string.cancel), false,
                v -> KeepADBSelfPairService.cancel(host)));
    }

    /**
     * After a grant on the phone: what is left behind. Shown for as long as this process
     * remembers the run; the closing notification says the same and stays in the shade.
     */
    private void addResult(LinearLayout row) {
        KeepADBSelfPairService.Status status = KeepADBSelfPairService.status();
        if (status.phase == KeepADBSelfPairService.Phase.DONE) {
            if (status.cleanup == KeepADBSelfPairService.Cleanup.SWITCHED_OFF) {
                row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_done_off)));
            } else if (status.cleanup == KeepADBSelfPairService.Cleanup.STILL_ON) {
                row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_done_still_on)));
            }
        }
        addRemovableNotes(row, status);
        if (status.phase == KeepADBSelfPairService.Phase.DONE) {
            addOptionalResult(row, KeepADBSelfPairService.requested());
        }
    }

    /**
     * #1123: the optional items, unticked, each with why KeepADB wants it. Only items Android has
     * not given yet are offered; background location includes location, so ticking it ticks and
     * locks the location box.
     */
    private void addOptionalChecklist(LinearLayout row, boolean withTitle) {
        if (!offersLocation() && !offersBackground() && !offersBattery()) return;
        if (withTitle) {
            TextView title = OnboardingActionSteps.label(host,
                    host.getString(R.string.selfpair_optional_title));
            title.setAccessibilityHeading(true);
            row.addView(title);
        }
        CheckBox locationBox = !offersLocation() ? null : optionalBox(row, OptionalGrant.LOCATION,
                R.string.onboarding_perm_location_title, R.string.selfpair_optional_location_why);
        if (offersBackground()) {
            CheckBox backgroundBox = optionalBox(row, OptionalGrant.BACKGROUND_LOCATION,
                    R.string.onboarding_perm_background_title,
                    R.string.selfpair_optional_background_why);
            if (locationBox != null) {
                lockLocation(locationBox, backgroundBox.isChecked());
                backgroundBox.setOnCheckedChangeListener((box, checked) -> {
                    tick(OptionalGrant.BACKGROUND_LOCATION, checked);
                    lockLocation(locationBox, checked);
                });
            }
        }
        if (offersBattery()) {
            optionalBox(row, OptionalGrant.BATTERY, R.string.onboarding_perm_battery_title,
                    R.string.selfpair_optional_battery_why);
        }
    }

    private boolean offersLocation() {
        return needs(KeepADBOnboarding.ITEM_LOCATION) && !OnboardingPermissions.isLocationGranted(host);
    }

    private boolean offersBackground() {
        return needs(KeepADBOnboarding.ITEM_BACKGROUND_LOCATION)
                && !KeepADBBackgroundLocation.isGranted(host);
    }

    private boolean offersBattery() {
        return needs(KeepADBOnboarding.ITEM_BATTERY) && !KeepADBBatteryOptimization.isExempt(host);
    }

    private boolean needs(String item) {
        return only == null || only.contains(item);
    }

    /** Background location is sent with location, so its box shows location as included. */
    private void lockLocation(CheckBox locationBox, boolean included) {
        locationBox.setEnabled(!included);
        locationBox.setChecked(included || ticked.contains(OptionalGrant.LOCATION));
    }

    /**
     * One item: its title, and below it in the muted style why KeepADB wants it. Both are the
     * box's own label, so the whole item is one touch target and is read as one.
     */
    private CheckBox optionalBox(LinearLayout row, OptionalGrant grant, int titleRes, int whyRes) {
        return checkItem(row, titleRes, whyRes, ticked.contains(grant), (view, checked) -> {
            // The locked location box mirrors background location; it is not a choice of its own.
            if (view.isEnabled()) tick(grant, checked);
        });
    }

    private CheckBox checkItem(LinearLayout row, int titleRes, int whyRes, boolean checked,
            android.widget.CompoundButton.OnCheckedChangeListener listener) {
        String title = host.getString(titleRes);
        android.text.SpannableStringBuilder label = new android.text.SpannableStringBuilder(title)
                .append('\n');
        int whyStart = label.length();
        label.append(host.getString(whyRes));
        // Relative to the box's 14sp, so the explanation follows the system font size (#1332).
        label.setSpan(new android.text.style.RelativeSizeSpan(13f / 14f), whyStart,
                label.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new android.text.style.ForegroundColorSpan(
                host.getColor(R.color.night_muted)), whyStart, label.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        CheckBox box = new CheckBox(host);
        box.setText(label);
        box.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        box.setTextColor(host.getColor(R.color.night_text));
        box.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        box.setMinHeight(OnboardingActionSteps.dp(host, 48));
        box.setPadding(box.getPaddingLeft(), OnboardingActionSteps.dp(host, 6),
                box.getPaddingRight(), OnboardingActionSteps.dp(host, 6));
        box.setChecked(checked);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = OnboardingActionSteps.dp(host, 4);
        row.addView(box, params);
        box.setOnCheckedChangeListener(listener);
        return box;
    }

    private void tick(OptionalGrant grant, boolean checked) {
        if (checked) {
            ticked.add(grant);
        } else {
            ticked.remove(grant);
        }
        updateRestoreButton();
    }

    /** Only optional items are missing: a run without one, or a key to keep, would do nothing. */
    private void updateRestoreButton() {
        if (restoreButton != null) restoreButton.setEnabled(!ticked.isEmpty() || keepKey);
    }

    /**
     * #1123: after a run, what each ticked item really is now, read from Android and not from the
     * command. A missing item offers the manual way right there, whatever Keep-Alive is set to:
     * the user asked for it.
     */
    private void addOptionalResult(LinearLayout row, Set<OptionalGrant> requested) {
        if (requested.isEmpty()) return;
        TextView title = OnboardingActionSteps.label(host,
                host.getString(R.string.selfpair_optional_result_title));
        title.setAccessibilityHeading(true);
        row.addView(title);
        boolean location = OnboardingPermissions.isLocationGranted(host);
        if (requested.contains(OptionalGrant.LOCATION)
                || requested.contains(OptionalGrant.BACKGROUND_LOCATION)) {
            resultLine(row, R.string.onboarding_perm_location_title, location);
            if (!location) {
                row.addView(OnboardingActionSteps.button(host, host.getString(
                        OnboardingPermissions.locationAction(host)
                                == OnboardingPermissions.Action.OPEN_SETTINGS
                                ? R.string.location_permission_settings_button
                                : R.string.location_permission_panel_grant_button),
                        false, v -> OnboardingPermissions.requestLocation(host)));
            }
        }
        if (requested.contains(OptionalGrant.BACKGROUND_LOCATION)) {
            boolean background = KeepADBBackgroundLocation.isGranted(host);
            resultLine(row, R.string.onboarding_perm_background_title, background);
            if (!background && location) {
                row.addView(OnboardingActionSteps.button(host, host.getString(
                        R.string.location_permission_settings_button), false,
                        v -> KeepADBBackgroundLocation.openSettings(host)));
            } else if (!background) {
                row.addView(OnboardingActionSteps.muted(host, host.getString(
                        R.string.onboarding_perm_background_blocked)));
            }
        }
        if (requested.contains(OptionalGrant.BATTERY)) {
            boolean exempt = KeepADBBatteryOptimization.isExempt(host);
            resultLine(row, R.string.onboarding_perm_battery_title, exempt);
            if (!exempt) {
                row.addView(OnboardingActionSteps.button(host, host.getString(
                        R.string.battery_optimization_button), false,
                        v -> KeepADBBatteryOptimization.openSettings(host)));
            }
        }
        row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_optional_revoke)));
        row.addView(OnboardingActionSteps.button(host, host.getString(
                R.string.selfpair_optional_app_settings), false,
                v -> OnboardingPermissions.openAppDetails(host)));
    }

    /** "Item: Done" or "Item: Missing"; the word carries the state, the colour reinforces it. */
    private void resultLine(LinearLayout row, int titleRes, boolean done) {
        OnboardingActionSteps.Tone tone = done
                ? OnboardingActionSteps.Tone.DONE : OnboardingActionSteps.Tone.MISSING;
        row.addView(OnboardingActionSteps.text(host, host.getString(
                R.string.selfpair_optional_result_line, host.getString(titleRes),
                host.getString(tone.labelRes)), 14, tone.color, 8));
        if (!done) {
            row.addView(OnboardingActionSteps.muted(host, host.getString(
                    R.string.selfpair_optional_result_missing)));
        }
    }

    /** One line per key this process paired: each left an entry the user may remove. */
    private void addRemovableNotes(LinearLayout row, KeepADBSelfPairService.Status status) {
        for (String fingerprint : status.fingerprints) {
            row.addView(OnboardingActionSteps.muted(host, KeepADBSelfPairService.removableNote(
                    host, fingerprint)));
        }
    }

    private void startSelfPair() {
        selfPairNeedsWifi = !KeepADBService.isWifiConnected(host);
        if (selfPairNeedsWifi) {
            selfPairPending = false;
            render.run();
            return;
        }
        if (!KeepADBSelfPairService.notificationsUsable(host)) {
            if (selfPairPending) {
                // Asked already and still missing: this way is closed.
                selfPairPending = false;
                selfPairNeedsNotifications = true;
                browserOpen = true;
                render.run();
                return;
            }
            // The code comes in through a notification reply; ask right before it is needed.
            selfPairPending = true;
            if (OnboardingPermissions.hasNotificationPermission()
                    && OnboardingPermissions.isNotificationMissing(host)) {
                OnboardingPermissions.requestNotifications(host);
            } else {
                OnboardingPermissions.openAppDetails(host);
            }
            return;
        }
        selfPairPending = false;
        selfPairNeedsNotifications = false;
        KeepADBSelfPairService.start(host, EnumSet.copyOf(ticked), keepKey);
        // The choice was for this run; the next one starts unticked (#1135 review).
        ticked.clear();
        keepKey = false;
    }

    private void openDeveloperOptions() {
        try {
            host.startActivity(new android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (android.content.ActivityNotFoundException e) {
            // The hint below the button says how to unlock them.
        }
    }

    private TextView foldToggle(int labelRes, boolean open, View.OnClickListener listener) {
        String label = host.getString(labelRes);
        TextView toggle = OnboardingActionSteps.body(host, label);
        if (!TelevisionUi.isTelevision(host)) {
            return KeepADBUiKit.foldToggle(toggle, host, label, open, listener);
        }
        String tag = "permission-fold:" + labelRes;
        toggle.setTag(tag);
        toggle.setBackgroundResource(R.drawable.ui_row);
        return KeepADBUiKit.foldToggle(toggle, host, label, open, v -> {
            listener.onClick(v);
            // Opening or closing a section redraws the permissions page and replaces the button.
            View replacement = host.findViewById(android.R.id.content).findViewWithTag(tag);
            if (replacement != null) replacement.requestFocusFromTouch();
        });
    }

    /** #961: browser-based WebUSB setup page on a computer. No network call from the app. */
    private void addBrowserHelp(LinearLayout row) {
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.onboarding_perm_browser_body)));
        row.addView(command(host.getString(R.string.onboarding_perm_browser_url)));
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.onboarding_perm_browser_prereq)));
        row.addView(OnboardingActionSteps.button(host, host.getString(R.string.selfpair_open_developer_options), false,
                v -> openDeveloperOptions()));
        row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.selfpair_developer_options_hint)));
        row.addView(OnboardingActionSteps.button(host, host.getString(R.string.setup_refresh), false,
                v -> refreshSystemPermission()));
    }

    /** The command for the computer, with the several-devices and problem help folded away. */
    private void addComputerHelp(LinearLayout row) {
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.onboarding_perm_system_body)));
        String grant = host.getString(R.string.setup_command, KeepADB.grantTarget(host));
        row.addView(command(grant));
        // #961: share sheet lets the user pass the command from phone to computer.
        if (!TelevisionUi.isTelevision(host)) {
            row.addView(OnboardingActionSteps.button(host,
                    host.getString(R.string.onboarding_share_command), false, v -> shareCommand(grant)));
        }
        row.addView(OnboardingActionSteps.button(host, host.getString(R.string.setup_refresh), false,
                v -> refreshSystemPermission()));
        row.addView(foldToggle(R.string.onboarding_perm_system_more,
                moreOpen, v -> {
                    moreOpen = !moreOpen;
                    render.run();
                }));
        if (!moreOpen) return;
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.setup_body)));
        row.addView(OnboardingActionSteps.label(host, host.getString(R.string.setup_multi_device_label)));
        row.addView(command(host.getString(R.string.setup_command_multi,
                KeepADB.grantTarget(host))));
        row.addView(OnboardingActionSteps.muted(host, host.getString(R.string.setup_multi_device_hint)));
        row.addView(OnboardingActionSteps.label(host, host.getString(R.string.setup_state_offline_title)));
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.setup_state_offline_body)));
        row.addView(OnboardingActionSteps.label(host, host.getString(R.string.setup_state_unauthorized_title)));
        row.addView(OnboardingActionSteps.body(host, host.getString(R.string.setup_state_unauthorized_body)));
    }

    private void refreshSystemPermission() {
        render.run();
        KeepADBWidget.refreshAll(host);
        KeepADBEndpointCoordinator.refresh(host);
    }

    private void shareCommand(String command) {
        android.content.Intent send = new android.content.Intent(
                android.content.Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, command);
        android.content.Intent chooser = android.content.Intent.createChooser(send,
                host.getString(R.string.onboarding_share_command));
        try {
            host.startActivity(chooser);
        } catch (android.content.ActivityNotFoundException ignored) {
            // No share target installed; the command above remains selectable.
        }
    }

    private TextView command(String text) {
        TextView view = OnboardingActionSteps.text(host, text, 13, R.color.text_yellow, 4);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextDirection(View.TEXT_DIRECTION_LTR);
        view.setTextIsSelectable(!TelevisionUi.isTelevision(host));
        return view;
    }
}
