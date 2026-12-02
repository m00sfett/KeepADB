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
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

/**
 * #1068: the screen of one profile switch, the minimal assistant: a name and one choice per
 * option, each with its explanation. Reached from Settings and from a profile tile that is not set
 * up. A tile whose profile includes a force mode opens it with {@link #EXTRA_CONFIRM_FORCE}: the
 * force dialog then shows with the profile's duration preselected, and only its confirm button
 * starts the mode (#763).
 */
public class ProfileActivity extends Activity {
    static final String EXTRA_SLOT = "slot";
    static final String EXTRA_CONFIRM_FORCE = "confirm_force";
    private static final String STATE_SELECTION = "profile_selection";

    private int slot;
    private EditText name;
    private RadioGroup keepAlive;
    private RadioGroup timer;
    private RadioGroup force;
    private RadioGroup webhook;
    private KeepADBForceDialog forceDialog;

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
        timer.setOnCheckedChangeListener((group, id) -> renderTimerWarning());

        KeepADBForceMode.Span[] spans = KeepADBForceMode.Span.values();
        String[] forceLabels = new String[spans.length + 1];
        forceLabels[0] = getString(R.string.profile_force_off);
        for (int i = 0; i < spans.length; i++) forceLabels[i + 1] = forceSpanLabel(spans[i]);
        addChoices(force, forceLabels,
                stored == null || stored.force == null ? 0 : stored.force.ordinal() + 1);

        if (savedInstanceState != null) restoreSelection(savedInstanceState);
        renderTimerWarning();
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
    }

    @Override
    protected void onDestroy() {
        if (forceDialog != null) forceDialog.dismiss();
        super.onDestroy();
    }

    private void restoreSelection(Bundle state) {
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
                KeepADBProfiles.Choice.values()[checkedIndex(webhook)]);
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
        KeepADBProfileTileService.refreshListening();
        Toast.makeText(this, R.string.profile_saved_toast, Toast.LENGTH_SHORT).show();
        renderButtons();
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
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.profile_add_tile_manual,
                        KeepADBProfileTileService.defaultName(this, slot)))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
