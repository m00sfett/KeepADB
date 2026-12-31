package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1068: the screen of one profile switch, the minimal assistant: a name and one choice per
 * option, each with its explanation. Reached from Settings and from a profile tile that is not set
 * up. A tile whose profile includes a force mode opens it with {@link #EXTRA_CONFIRM_FORCE}: the
 * force dialog then shows with the profile's duration preselected, and only its confirm button
 * starts the mode (#763).
 *
 * <p>#1068 b: the fixed TCP port option is enabled only while {@link
 * KeepADBProfiles#isFixedPortAvailable}; otherwise a hint leads to its Settings card. Turning it on
 * shows the approved warning and asks for the port number once for this profile. That confirmation
 * is stored with Save, like every other choice here.
 */
public class ProfileActivity extends Activity {
    static final String EXTRA_SLOT = "slot";
    static final String EXTRA_CONFIRM_FORCE = "confirm_force";
    private static final String STATE_SELECTION = "profile_selection";
    private static final String STATE_FIXED_PORT = "profile_fixed_port";
    private static final String STATE_FIXED_PORT_PENDING = "profile_fixed_port_pending";
    private static final String STATE_NO_TIMER_DISMISSED = "profile_fixed_port_no_timer_dismissed";

    private int slot;
    private EditText name;
    private RadioGroup keepAlive;
    private RadioGroup timer;
    private RadioGroup force;
    private RadioGroup webhook;
    private KeepADBForceDialog forceDialog;
    private CheckBox fixedPort;
    /** The confirmation given in this screen (its token); stored with the next Save. */
    private String fixedPortConfirmedPending;
    private boolean noTimerWarningDismissed;
    private AlertDialog fixedPortDialog;
    /** #1220: the manual "add tile" hint of API 30-32, dismissed with the activity. */
    private AlertDialog addTileHint;

    static Intent intent(Context context, int slot, boolean confirmForce) {
        return new Intent(context, ProfileActivity.class)
                .putExtra(EXTRA_SLOT, slot)
                .putExtra(EXTRA_CONFIRM_FORCE, confirmForce);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        slot = getIntent().getIntExtra(EXTRA_SLOT, 0);
        if (!KeepADBProfiles.isValidSlot(slot)) {
            finish();
            return;
        }
        setContentView(R.layout.activity_profile);
        KeepADBWindowInsets.apply(getWindow(), findViewById(R.id.header_bar),
                findViewById(R.id.profile_body));
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        ((TextView) findViewById(R.id.profile_title)).setText(getString(R.string.profile_title, slot));

        KeepADBProfiles.Profile stored = KeepADBProfiles.load(this, slot);
        name = findViewById(R.id.profile_name);
        name.setFilters(new InputFilter[] {
                new InputFilter.LengthFilter(KeepADBProfiles.MAX_LABEL_LENGTH)});
        name.setHint(KeepADBProfileTileService.defaultName(this, slot));
        if (stored != null) name.setText(stored.label);

        keepAlive = findViewById(R.id.profile_keep_alive);
        webhook = findViewById(R.id.profile_webhook);
        timer = findViewById(R.id.profile_timer);
        force = findViewById(R.id.profile_force);
        String[] choices = {getString(R.string.profile_choice_unchanged),
                getString(R.string.profile_choice_on), getString(R.string.profile_choice_off)};
        addChoices(keepAlive, choices, stored == null ? 0 : stored.keepAlive.ordinal());
        addChoices(webhook, choices, stored == null ? 0 : stored.webhook.ordinal());

        ((TextView) findViewById(R.id.profile_timer_help)).setText(getString(
                R.string.profile_timer_help,
                KeepADBTimerText.duration(this, KeepADBTimer.Duration.DEFAULT)));
        String[] durations = KeepADBTimerText.durations(this);
        String[] timerLabels = new String[durations.length + 1];
        timerLabels[0] = getString(R.string.profile_timer_none);
        System.arraycopy(durations, 0, timerLabels, 1, durations.length);
        // A new profile suggests the default duration; "no timer" is a deliberate choice.
        KeepADBTimer.Duration suggested = stored == null ? KeepADBTimer.Duration.DEFAULT : stored.timer;
        addChoices(timer, timerLabels, suggested == null ? 0 : suggested.ordinal() + 1);
        timer.setOnCheckedChangeListener((group, id) -> {
            renderTimerWarning();
            renderFixedPort();
        });

        KeepADBForceMode.Span[] spans = KeepADBForceMode.Span.values();
        String[] forceLabels = new String[spans.length + 1];
        forceLabels[0] = getString(R.string.profile_force_off);
        for (int i = 0; i < spans.length; i++) forceLabels[i + 1] = forceSpanLabel(spans[i]);
        addChoices(force, forceLabels,
                stored == null || stored.force == null ? 0 : stored.force.ordinal() + 1);

        fixedPort = findViewById(R.id.profile_fixed_port);
        fixedPort.setSaveEnabled(false); // Restored below with the rest of the selection.
        fixedPort.setChecked(stored != null && stored.fixedPort);
        fixedPort.setOnClickListener(v -> onFixedPortClicked());
        findViewById(R.id.profile_fixed_port_confirm).setOnClickListener(
                v -> showFixedPortConfirmation(false));
        findViewById(R.id.profile_fixed_port_settings).setOnClickListener(v -> startActivity(
                new Intent(this, SettingsActivity.class)
                        .putExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, true)));
        View dismiss = findViewById(R.id.profile_fixed_port_no_timer_dismiss);
        dismiss.setContentDescription(getString(R.string.warnings_close,
                getString(R.string.fixed_port_title)));
        dismiss.setOnClickListener(v -> {
            noTimerWarningDismissed = true;
            renderFixedPort();
            v.announceForAccessibility(getString(R.string.warnings_closed,
                    getString(R.string.fixed_port_title)));
        });

        if (savedInstanceState != null) restoreSelection(savedInstanceState);
        renderTimerWarning();
        renderFixedPort();
        renderButtons();

        findViewById(R.id.profile_save).setOnClickListener(v -> save());
        findViewById(R.id.profile_delete).setOnClickListener(v -> delete());
        findViewById(R.id.profile_add_tile).setOnClickListener(v -> addTile());

        forceDialog = new KeepADBForceDialog(this, this::finish);
        if (savedInstanceState != null) {
            forceDialog.restore(savedInstanceState);
        } else if (getIntent().getBooleanExtra(EXTRA_CONFIRM_FORCE, false)
                && stored != null && stored.force != null) {
            forceDialog.show(stored.force, false);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (forceDialog == null) return;
        forceDialog.saveState(outState);
        outState.putIntArray(STATE_SELECTION, new int[] {checkedIndex(keepAlive),
                checkedIndex(timer), checkedIndex(force), checkedIndex(webhook)});
        outState.putBoolean(STATE_FIXED_PORT, fixedPort.isChecked());
        outState.putString(STATE_FIXED_PORT_PENDING, fixedPortConfirmedPending);
        outState.putBoolean(STATE_NO_TIMER_DISMISSED, noTimerWarningDismissed);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The global confirmation or the pairing may have changed in Settings meanwhile.
        if (fixedPort != null) renderFixedPort();
    }

    @Override
    protected void onDestroy() {
        if (forceDialog != null) forceDialog.dismiss();
        if (addTileHint != null) addTileHint.dismiss();
        if (fixedPortDialog != null) {
            fixedPortDialog.setOnDismissListener(null);
            fixedPortDialog.dismiss();
        }
        super.onDestroy();
    }

    private void restoreSelection(Bundle state) {
        fixedPort.setChecked(state.getBoolean(STATE_FIXED_PORT, fixedPort.isChecked()));
        fixedPortConfirmedPending = state.getString(STATE_FIXED_PORT_PENDING);
        noTimerWarningDismissed = state.getBoolean(STATE_NO_TIMER_DISMISSED, false);
        int[] selection = state.getIntArray(STATE_SELECTION);
        if (selection == null || selection.length != 4) return;
        RadioGroup[] groups = {keepAlive, timer, force, webhook};
        for (int i = 0; i < groups.length; i++) {
            if (selection[i] >= 0 && selection[i] < groups[i].getChildCount()) {
                groups[i].check(groups[i].getChildAt(selection[i]).getId());
            }
        }
    }

    private void addChoices(RadioGroup group, String[] labels, int checked) {
        group.removeAllViews();
        for (int i = 0; i < labels.length; i++) {
            RadioButton choice = new RadioButton(this);
            choice.setId(View.generateViewId());
            choice.setText(labels[i]);
            choice.setTextColor(getColor(R.color.text_yellow));
            choice.setTextSize(15);
            choice.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            choice.setMinHeight(KeepADBUiKit.dp(this, 48));
            group.addView(choice, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i == checked) group.check(choice.getId());
        }
    }

    private static int checkedIndex(RadioGroup group) {
        View checked = group.findViewById(group.getCheckedRadioButtonId());
        return checked == null ? 0 : group.indexOfChild(checked);
    }

    private String forceSpanLabel(KeepADBForceMode.Span span) {
        switch (span) {
            case HOURS_24:
                return getString(R.string.force_duration_24h);
            case DAYS_7:
                return getString(R.string.force_duration_7d);
            case DAYS_30:
                return getString(R.string.force_duration_30d);
            case UNLIMITED:
                return getString(R.string.force_duration_unlimited);
            case HOUR_1:
            default:
                return getString(R.string.force_duration_1h);
        }
    }

    /** The explicit warning while "no timer" is chosen. */
    private void renderTimerWarning() {
        findViewById(R.id.profile_timer_warning).setVisibility(
                checkedIndex(timer) == 0 ? View.VISIBLE : View.GONE);
    }

    /**
     * Whether this profile's fixed port counts as confirmed: stored and valid, or done here for
     * today's port, global confirmation and consent generation (an import bumps the latter).
     */
    private boolean isFixedPortConfirmedHere() {
        return isPendingConfirmationValid() || KeepADBProfiles.isFixedPortConfirmed(this, slot);
    }

    private boolean isPendingConfirmationValid() {
        return KeepADBProfiles.isFixedPortAvailable(this)
                && KeepADBProfiles.confirmationToken(this).equals(fixedPortConfirmedPending);
    }

    /**
     * The fixed-port block: the option (it can always be turned off), the hint while it is not
     * available, the confirmation state, and the dismissable warning while it has no timer.
     */
    void renderFixedPort() {
        boolean available = KeepADBProfiles.isFixedPortAvailable(this);
        boolean checked = fixedPort.isChecked();
        boolean confirmed = isFixedPortConfirmedHere();
        int port = KeepADBPreferences.getFixedPort(this);
        ((TextView) findViewById(R.id.profile_fixed_port_help)).setText(
                getString(R.string.profile_fixed_port_help, port));
        fixedPort.setEnabled(available || checked);
        int hint = available ? View.GONE : View.VISIBLE;
        findViewById(R.id.profile_fixed_port_unavailable).setVisibility(hint);
        findViewById(R.id.profile_fixed_port_settings).setVisibility(hint);
        TextView status = findViewById(R.id.profile_fixed_port_status);
        status.setVisibility(checked && available ? View.VISIBLE : View.GONE);
        status.setText(confirmed ? getString(R.string.profile_fixed_port_confirmed, port)
                : getString(R.string.profile_fixed_port_unconfirmed));
        findViewById(R.id.profile_fixed_port_confirm).setVisibility(
                checked && available && !confirmed ? View.VISIBLE : View.GONE);
        findViewById(R.id.profile_fixed_port_no_timer).setVisibility(
                checked && checkedIndex(timer) == 0 && !noTimerWarningDismissed
                        ? View.VISIBLE : View.GONE);
    }

    private void onFixedPortClicked() {
        if (!fixedPort.isChecked()) {
            fixedPortConfirmedPending = null;
        } else if (!KeepADBProfiles.isFixedPortAvailable(this)) {
            fixedPort.setChecked(false);
        } else if (!isFixedPortConfirmedHere()) {
            showFixedPortConfirmation(true);
        }
        renderFixedPort();
    }

    /**
     * The one-time confirmation of this profile: the approved warning, the profile's name, and the
     * port number typed by the user. With {@code fromOption} a dismissal turns the option off again.
     */
    void showFixedPortConfirmation(boolean fromOption) {
        int port = KeepADBPreferences.getFixedPort(this);
        String label = KeepADBProfiles.normalizeLabel(
                name.getText() == null ? null : name.getText().toString());
        if (label == null) label = KeepADBProfileTileService.defaultName(this, slot);
        String tokenAtOpen = KeepADBProfiles.confirmationToken(this);
        int padding = KeepADBUiKit.dp(this, 20);
        android.widget.LinearLayout content = new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        content.setPadding(padding, padding / 2, padding, 0);
        TextView text = new TextView(this);
        text.setText(getString(R.string.fixed_port_warning) + "\n\n"
                + getString(R.string.profile_fixed_port_confirm_prompt, port));
        text.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        content.addView(text);
        EditText typed = new EditText(this);
        typed.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        typed.setTextDirection(View.TEXT_DIRECTION_LTR);
        typed.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        typed.setContentDescription(getString(R.string.profile_fixed_port_confirm_prompt, port));
        typed.setMinHeight(KeepADBUiKit.dp(this, 48));
        content.addView(typed);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.profile_fixed_port_confirm_title, label))
                .setView(scroll)
                .setPositiveButton(R.string.profile_fixed_port_confirm, (d, which) -> {
                    // Only for exactly what the dialog showed: a port, global confirmation or
                    // import changed meanwhile rejects it (#1068 b review).
                    if (String.valueOf(port).equals(typed.getText().toString().trim())
                            && KeepADBProfiles.isFixedPortAvailable(this)
                            && tokenAtOpen.equals(KeepADBProfiles.confirmationToken(this))) {
                        fixedPortConfirmedPending = tokenAtOpen;
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (fixedPortDialog == d) fixedPortDialog = null;
            if (fromOption && !isFixedPortConfirmedHere()) fixedPort.setChecked(false);
            renderFixedPort();
        });
        typed.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                android.widget.Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (confirm != null) confirm.setEnabled(String.valueOf(port).equals(s.toString().trim()));
            }
        });
        fixedPortDialog = dialog;
        KeepADBTouchGuard.showGuarded(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
    }

    /** Tests: the open manual "add tile" hint, or null. */
    AlertDialog getAddTileHintForTesting() {
        return addTileHint;
    }

    /** Tests: the open fixed-port confirmation, or null. */
    AlertDialog getFixedPortDialog() {
        return fixedPortDialog;
    }

    /** "Add tile" and "Remove" only for a profile that exists. */
    private void renderButtons() {
        int visibility = KeepADBProfiles.load(this, slot) != null ? View.VISIBLE : View.GONE;
        findViewById(R.id.profile_add_tile).setVisibility(visibility);
        findViewById(R.id.profile_delete).setVisibility(visibility);
    }

    /** The profile as the screen shows it; null without a valid name. */
    KeepADBProfiles.Profile current() {
        String label = KeepADBProfiles.normalizeLabel(
                name.getText() == null ? null : name.getText().toString());
        if (label == null) return null;
        int timerIndex = checkedIndex(timer);
        int forceIndex = checkedIndex(force);
        return new KeepADBProfiles.Profile(slot, label,
                KeepADBProfiles.Choice.values()[checkedIndex(keepAlive)],
                timerIndex == 0 ? null : KeepADBTimer.Duration.values()[timerIndex - 1],
                forceIndex == 0 ? null : KeepADBForceMode.Span.values()[forceIndex - 1],
                KeepADBProfiles.Choice.values()[checkedIndex(webhook)], fixedPort.isChecked());
    }

    private void save() {
        KeepADBProfiles.Profile profile = current();
        View error = findViewById(R.id.profile_name_error);
        if (profile == null) {
            error.setVisibility(View.VISIBLE);
            name.requestFocus();
            return;
        }
        error.setVisibility(View.GONE);
        if (!KeepADBProfiles.save(this, profile)) {
            Toast.makeText(this, R.string.toggle_failed_toast, Toast.LENGTH_LONG).show();
            return;
        }
        if (profile.fixedPort && isPendingConfirmationValid()
                && KeepADBProfiles.confirmFixedPort(this, slot)) {
            fixedPortConfirmedPending = null;
        }
        KeepADBProfileTileService.refreshListening();
        Toast.makeText(this, R.string.profile_saved_toast, Toast.LENGTH_SHORT).show();
        renderButtons();
        renderFixedPort();
    }

    private void delete() {
        KeepADBProfiles.delete(this, slot);
        KeepADBProfileTileService.refreshListening();
        finish();
    }

    /** API 33+: the system's own "add tile" prompt; below that, how to add it by hand. */
    private void addTile() {
        KeepADBProfiles.Profile profile = KeepADBProfiles.load(this, slot);
        if (profile == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            StatusBarManager statusBar = getSystemService(StatusBarManager.class);
            if (statusBar != null) {
                statusBar.requestAddTileService(
                        new ComponentName(this, KeepADBProfileTileService.tileClass(slot)),
                        profile.label, Icon.createWithResource(this, R.drawable.ic_keepadb),
                        getMainExecutor(), result -> { });
                return;
            }
        }
        if (addTileHint != null) addTileHint.dismiss();
        addTileHint = new AlertDialog.Builder(this)
                .setMessage(getString(R.string.profile_add_tile_manual,
                        KeepADBProfileTileService.defaultName(this, slot)))
                .setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener(d -> {
                    if (addTileHint == d) addTileHint = null;
                })
                .show();
    }
}
