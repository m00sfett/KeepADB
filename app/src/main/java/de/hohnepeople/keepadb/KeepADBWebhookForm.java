package de.hohnepeople.keepadb;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.privacy.KeepADBUrlRedaction;

import java.util.Locale;

/**
 * Owns the register-webhook form for {@link SettingsActivity}: input/toggle/error/cleartext-
 * warning views, the URL-normalization rule, the unsaved-draft round-trip through a {@link Bundle},
 * and the three explicit actions (save, enable/disable, clear).
 *
 * <p>Extracted by #595 (codequality review CQ-02). The URL-trim-and-sanitize step used to be
 * duplicated between the enable path and the save path; it now lives once in {@link
 * #readAndNormalizeInput()}. The different empty-input rules between save (silently clears the
 * saved URL unless the webhook is enabled) and enable (always rejects an empty/invalid URL) are
 * unchanged -- they are a real product distinction, not incidental duplication.
 *
 * <p>{@link SettingsActivity} stays the lifecycle owner: it creates one instance in {@code
 * onCreate} and calls {@link #restoreDraft}, {@link #ensureDraftInitialized} (from {@code
 * onResume}), {@link #saveState} and {@link #refreshVisual} (from its own {@code refresh()}) at the
 * matching lifecycle points. {@link SettingsActivity#resolveWebhookDraft} stays put -- it was
 * already a good, narrow boundary (a pure function with its own direct contract tests) and moving
 * it here would only have added an indirection without changing what it guards.
 */
final class KeepADBWebhookForm {
    // Bundle key of the unsaved URL draft (#595: owned by the form; value unchanged).
    static final String STATE_WEBHOOK_DRAFT_URL = "settings_webhook_draft_url";

    private final Activity activity;
    private final Runnable onChange;

    private final Switch toggle;
    /** #1034: opens the collapsed Settings card when an enable is refused; null elsewhere. */
    private final Runnable onRefused;
    /** #1034 review: true for the Settings header switch, which enables only the saved URL. */
    private final boolean enablesSavedUrlOnly;
    private final EditText urlInput;
    /** #904: stands in for {@link #urlInput} while the app privacy switch masks the URL. */
    private final TextView urlMasked;
    private final android.widget.Button urlShow;
    private final TextView error;
    private final TextView cleartextWarning;
    private final View vpnHint;
    private final Switch periodicToggle;
    private final RadioGroup periodicIntervals;

    private static final int[] PERIODIC_RADIO_IDS = {
            R.id.settings_webhook_periodic_15m,
            R.id.settings_webhook_periodic_30m,
            R.id.settings_webhook_periodic_1h,
            R.id.settings_webhook_periodic_4h,
            R.id.settings_webhook_periodic_12h,
            R.id.settings_webhook_periodic_24h,
    };
    private static final KeepADBPeriodicReport.Interval[] PERIODIC_INTERVALS = {
            KeepADBPeriodicReport.Interval.MIN_15,
            KeepADBPeriodicReport.Interval.MIN_30,
            KeepADBPeriodicReport.Interval.HOUR_1,
            KeepADBPeriodicReport.Interval.HOURS_4,
            KeepADBPeriodicReport.Interval.HOURS_12,
            KeepADBPeriodicReport.Interval.HOURS_24,
    };

    private boolean draftInitialized;
    /** True while this class sets the field itself, so the watcher can tell the user's typing apart. */
    private boolean programmatic;
    /** The last change of the field was typed by the user (#904); see {@link #refreshUrlMask}. */
    private boolean typedByUser;

    /** @param onChange invoked after every action that used to end its click listener in refresh(). */
    KeepADBWebhookForm(Activity activity, Runnable onChange) {
        this(activity, activity.getWindow().getDecorView(), onChange);
    }

    /**
     * The Settings form (#1034): the enable switch sits in the section header ({@code
     * headerToggle}) and the form's own switch row is hidden, so there is one switch. A refused
     * enable runs {@code onRefused} before the error is shown, so the collapsed card can open.
     *
     * @param onChange invoked after every action that used to end its click listener in refresh().
     */
    KeepADBWebhookForm(Activity activity, Runnable onChange, Switch headerToggle,
            Runnable onRefused) {
        this(activity, activity.getWindow().getDecorView(), onChange, headerToggle, onRefused);
    }

    /**
     * The form inside {@code root}: the Settings and the setup assistant (#768) both inflate
     * {@code view_webhook_form} and get the same validated save, enable and clear paths.
     */
    KeepADBWebhookForm(Activity activity, View root, Runnable onChange) {
        this(activity, root, onChange, null, null);
    }

    private KeepADBWebhookForm(Activity activity, View root, Runnable onChange,
            Switch headerToggle, Runnable onRefused) {
        this.activity = activity;
        this.onChange = onChange;
        this.onRefused = onRefused;
        this.enablesSavedUrlOnly = headerToggle != null;

        Switch toggle = root.findViewById(R.id.settings_webhook_toggle);
        if (headerToggle != null) {
            toggle.setVisibility(View.GONE);
            toggle = headerToggle;
        }
        EditText urlInput = root.findViewById(R.id.settings_webhook_url);
        TextView error = root.findViewById(R.id.settings_webhook_error);
        TextView cleartextWarning = root.findViewById(R.id.settings_webhook_cleartext_warning);
        android.widget.Button save = root.findViewById(R.id.settings_webhook_save);
        android.widget.Button clear = root.findViewById(R.id.settings_webhook_clear);
        this.toggle = toggle;
        this.urlInput = urlInput;
        this.urlMasked = root.findViewById(R.id.settings_webhook_url_masked);
        this.urlShow = root.findViewById(R.id.settings_webhook_url_show);
        KeepADBPrivacy.bindShowButton(urlShow, KeepADBPrivacy.SCOPE_WEBHOOK, () -> {
            refreshVisual();
            onChange.run();
        });
        this.error = error;
        this.cleartextWarning = cleartextWarning;
        this.vpnHint = root.findViewById(R.id.settings_webhook_vpn_hint);
        this.periodicToggle = root.findViewById(R.id.settings_webhook_periodic_toggle);
        this.periodicIntervals = root.findViewById(R.id.settings_webhook_periodic_intervals);
        KeepADBTouchGuard.guard(toggle, save, periodicToggle);
        root.findViewById(R.id.settings_webhook_vpn_battery).setOnClickListener(
                v -> KeepADBBatteryOptimization.openOptimizationList(activity));
        root.findViewById(R.id.settings_webhook_vpn_settings).setOnClickListener(
                v -> KeepADBBatteryOptimization.openVpnSettings(activity));

        // The field wraps long text and the hint at large font sizes (#791); a URL never holds a
        // line break, so Enter must not add one.
        urlInput.setFilters(new android.text.InputFilter[] {
                (source, start, end, dest, dstart, dend) -> {
                    for (int i = start; i < end; i++) {
                        char c = source.charAt(i);
                        if (c == '\n' || c == '\r') {
                            return source.subSequence(start, end).toString().replaceAll("[\\r\\n]", "");
                        }
                    }
                    return null;
                }});

        // #803: the multi-line input type keeps the field wrapping, but makes the keyboard show an
        // Enter key that only inserts a (filtered) line break. A raw URI type without the multi-line
        // flag makes the IME offer Done again; the TextView stays non-single-line, so it still wraps.
        urlInput.setRawInputType(
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);

        urlInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int count, int after) {
                if (!programmatic) typedByUser = true;
                String text = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                boolean isHttp = text.startsWith("http://");
                cleartextWarning.setVisibility(isHttp ? View.VISIBLE : View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        toggle.setOnClickListener(v -> onToggleClicked());
        save.setOnClickListener(v -> onSaveClicked());
        clear.setOnClickListener(v -> onClearClicked());
        if (periodicToggle != null) {
            periodicToggle.setOnClickListener(v -> onPeriodicToggleClicked());
        }
        if (periodicIntervals != null) {
            for (int i = 0; i < PERIODIC_RADIO_IDS.length; i++) {
                View radio = periodicIntervals.findViewById(PERIODIC_RADIO_IDS[i]);
                if (radio == null) continue;
                KeepADBPeriodicReport.Interval chosen = PERIODIC_INTERVALS[i];
                radio.setOnClickListener(v -> onPeriodicIntervalSelected(chosen));
            }
        }
    }

    /** Call from {@code SettingsActivity#onCreate} with the incoming (possibly null) state. */
    void restoreDraft(Bundle savedInstanceState) {
        if (savedInstanceState != null
                && savedInstanceState.containsKey(STATE_WEBHOOK_DRAFT_URL)) {
            setFieldText(SettingsActivity.resolveWebhookDraft(
                    KeepADBPreferences.getRegisterWebhookUrl(activity),
                    savedInstanceState.getString(STATE_WEBHOOK_DRAFT_URL), true));
            draftInitialized = true;
        }
    }

    /**
     * Call from {@code SettingsActivity#onResume}: on a fresh (non-restored) instance the draft
     * still needs to be seeded from the persisted URL exactly once.
     */
    void ensureDraftInitialized() {
        if (!draftInitialized) {
            setFieldText(SettingsActivity.resolveWebhookDraft(
                    KeepADBPreferences.getRegisterWebhookUrl(activity), null, false));
            draftInitialized = true;
        }
    }

    /**
     * #1001: after a settings import the saved URL may have changed underneath the field; drop any
     * unsaved input and show the saved URL, so a later "enable" never re-saves the old one.
     */
    void reloadFromPreferences() {
        setFieldText(SettingsActivity.resolveWebhookDraft(
                KeepADBPreferences.getRegisterWebhookUrl(activity), null, false));
        draftInitialized = true;
        error.setVisibility(View.GONE);
        refreshVisual();
    }

    private void setFieldText(CharSequence text) {
        programmatic = true;
        try {
            urlInput.setText(text);
        } finally {
            programmatic = false;
        }
    }

    /**
     * #904: while the app privacy switch is on and the webhook field has no "Show", the field is
     * replaced by the URL with its host masked (the shared display rule of {@link
     * KeepADBUrlRedaction#forDisplay(String, boolean)}) and a "Show" button. Focus never lifts the
     * mask. The one exception is the user's own new input: with no URL saved yet, text typed into
     * the field is shown as typed, because there is nothing saved to hide. Any text the field
     * holds while a URL is saved (the saved one, an edit of it, a restored draft) is masked.
     */
    private void refreshUrlMask() {
        String typed = urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        String saved = KeepADBPreferences.getRegisterWebhookUrl(activity);
        boolean ownInput = typedByUser && (saved == null || saved.isEmpty());
        boolean mask = !typed.isEmpty() && !ownInput
                && KeepADBPrivacy.isMasked(activity, KeepADBPrivacy.SCOPE_WEBHOOK);
        urlInput.setVisibility(mask ? View.GONE : View.VISIBLE);
        urlMasked.setVisibility(mask ? View.VISIBLE : View.GONE);
        urlShow.setVisibility(mask ? View.VISIBLE : View.GONE);
        urlMasked.setText(mask ? KeepADBUrlRedaction.forDisplay(typed, true) : "");
    }

    /** Call from {@code SettingsActivity#onSaveInstanceState}. */
    void saveState(Bundle outState) {
        outState.putString(STATE_WEBHOOK_DRAFT_URL,
                urlInput.getText() == null ? "" : urlInput.getText().toString());
    }

    /** Call from {@code SettingsActivity#refresh()} to re-render the toggle and cleartext warning. */
    void refreshVisual() {
        boolean webhookEnabled = KeepADBPreferences.isRegisterWebhookEnabled(activity);
        toggle.setChecked(webhookEnabled);
        // #891: the VPN battery hint only matters while reports are actually sent.
        vpnHint.setVisibility(webhookEnabled ? View.VISIBLE : View.GONE);
        refreshPeriodicSection();

        refreshUrlMask();

        String urlToCheck = (urlInput != null && urlInput.getText() != null)
                ? urlInput.getText().toString().trim()
                : KeepADBPreferences.getRegisterWebhookUrl(activity);
        boolean showCleartextWarning = urlToCheck != null
                && urlToCheck.toLowerCase(Locale.ROOT).startsWith("http://");
        cleartextWarning.setVisibility(showCleartextWarning ? View.VISIBLE : View.GONE);
    }

    /**
     * Trims the field, runs {@link WebhookUrlCodec#sanitize}, and writes the
     * sanitized value back into the field when it differs -- the one normalization step the enable
     * and save actions used to duplicate.
     */
    private String readAndNormalizeInput() {
        String inputUrl = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
        String sanitized = WebhookUrlCodec.sanitize(inputUrl);
        if (sanitized != null && !sanitized.equals(inputUrl)) {
            setFieldText(sanitized);
            inputUrl = sanitized;
        }
        return inputUrl;
    }

    /**
     * The one enable path shared by the toggle and "save URL" (#733): persists the already valid,
     * normalized URL, turns the webhook on, re-renders the toggle and kicks the coordinator.
     */
    private void activateWebhook(String validUrl) {
        error.setVisibility(View.GONE);
        // #911: the same enable path the widgets use.
        KeepADBWebhookSync.enable(activity, validUrl);
        toggle.setChecked(true);
        vpnHint.setVisibility(View.VISIBLE);
        Toast.makeText(activity, R.string.settings_webhook_enabled_toast, Toast.LENGTH_SHORT).show();
    }

    private void onToggleClicked() {
        boolean wantEnabled = toggle.isChecked();
        if (wantEnabled) {
            // #1034 review: the Settings header switch changes only the enabled state. It turns
            // on the saved URL and leaves an unsaved draft in the field alone; "Save URL" is the
            // way to store a new one. The assistant's own switch keeps enabling what is typed.
            String inputUrl = enablesSavedUrlOnly
                    ? KeepADBPreferences.getRegisterWebhookUrl(activity)
                    : readAndNormalizeInput();
            if (!WebhookUrlCodec.isValid(inputUrl)) {
                toggle.setChecked(false);
                if (onRefused != null) onRefused.run();
                // #1045: a valid URL in the field that is not saved yet is not "invalid"; point
                // to "Save URL" instead. The draft is only read here, never rewritten.
                error.setText(enablesSavedUrlOnly && hasValidUnsavedDraft()
                        ? R.string.settings_webhook_error_save_first
                        : R.string.settings_webhook_error_missing_url);
                error.setVisibility(View.VISIBLE);
                urlInput.requestFocus();
                return;
            }
            activateWebhook(inputUrl);
        } else {
            error.setVisibility(View.GONE);
            KeepADBWebhookSync.disable(activity);
            Toast.makeText(activity, R.string.settings_webhook_disabled_toast, Toast.LENGTH_SHORT).show();
        }
        onChange.run();
    }

    /** #1045: whether the field holds a valid URL that differs from the saved one. */
    private boolean hasValidUnsavedDraft() {
        String draft = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
        String sanitized = WebhookUrlCodec.sanitize(draft);
        return sanitized != null && WebhookUrlCodec.isValid(sanitized)
                && !sanitized.equals(KeepADBPreferences.getRegisterWebhookUrl(activity));
    }

    private void onPeriodicToggleClicked() {
        boolean enabled = periodicToggle.isChecked();
        KeepADBPreferences.setPeriodicWebhookReportEnabled(activity, enabled);
        KeepADBPeriodicReport.sync(activity);
        refreshPeriodicSection();
        onChange.run();
    }

    private void onPeriodicIntervalSelected(KeepADBPeriodicReport.Interval chosen) {
        boolean changed = chosen != KeepADBPreferences.getPeriodicWebhookInterval(activity);
        KeepADBPreferences.setPeriodicWebhookInterval(activity, chosen);
        if (changed) {
            KeepADBPeriodicReport.reschedule(activity);
        }
        onChange.run();
    }

    private void refreshPeriodicSection() {
        if (periodicToggle == null || periodicIntervals == null) return;
        boolean periodicEnabled = KeepADBPreferences.isPeriodicWebhookReportEnabled(activity);
        int selectedRadioId = radioIdForInterval(
                KeepADBPreferences.getPeriodicWebhookInterval(activity));
        periodicToggle.setChecked(periodicEnabled);
        periodicIntervals.setVisibility(periodicEnabled ? View.VISIBLE : View.GONE);
        if (periodicEnabled && periodicIntervals.getCheckedRadioButtonId() != selectedRadioId) {
            periodicIntervals.check(selectedRadioId);
        }
    }

    private static int radioIdForInterval(KeepADBPeriodicReport.Interval interval) {
        for (int i = 0; i < PERIODIC_INTERVALS.length; i++) {
            if (PERIODIC_INTERVALS[i] == interval) return PERIODIC_RADIO_IDS[i];
        }
        return R.id.settings_webhook_periodic_4h;
    }

    /**
     * #888: "Next" in the setup assistant. A typed URL that differs from the stored one is saved
     * exactly like "Save URL"; an empty or unchanged field is left alone. Returns false when the URL
     * was invalid and the error is shown, so the step stays open instead of discarding the input.
     */
    boolean applyTypedUrl() {
        String typed = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
        if (typed.isEmpty()) return true;
        String sanitized = WebhookUrlCodec.sanitize(typed);
        if (sanitized != null && sanitized.equals(KeepADBPreferences.getRegisterWebhookUrl(activity))) {
            return true;
        }
        return save();
    }

    private void onSaveClicked() {
        save();
    }

    /** "Save URL"; returns false when it showed an error instead of saving. */
    private boolean save() {
        String inputUrl = readAndNormalizeInput();
        if (inputUrl.isEmpty()) {
            if (KeepADBPreferences.isRegisterWebhookEnabled(activity)) {
                error.setText(R.string.settings_webhook_error_missing_url);
                error.setVisibility(View.VISIBLE);
                return false;
            }
            KeepADBPreferences.setRegisterWebhookUrl(activity, null);
            error.setVisibility(View.GONE);
            Toast.makeText(activity, R.string.settings_webhook_saved_toast, Toast.LENGTH_SHORT).show();
            onChange.run();
            return true;
        }
        if (!WebhookUrlCodec.isValid(inputUrl)) {
            error.setText(R.string.settings_webhook_error_invalid_url);
            error.setVisibility(View.VISIBLE);
            urlInput.requestFocus();
            return false;
        }
        if (!KeepADBPreferences.isRegisterWebhookEnabled(activity)) {
            // #733: saving a valid URL also switches the webhook on; its toast replaces "saved".
            activateWebhook(inputUrl);
            onChange.run();
            return true;
        }
        error.setVisibility(View.GONE);
        KeepADBPreferences.setRegisterWebhookUrl(activity, inputUrl);
        long beforeRefresh = KeepADBRegisterClient.currentOperation();
        KeepADBEndpointCoordinator.refresh(activity);
        // #869: saving is an explicit request to report now, also with an unchanged URL after the
        // retry series was given up on; it joins the report the refresh may just have started,
        // also one that already finished (#918), so a save never sends two POSTs.
        KeepADBRegisterClient.requestResyncNowSince(activity, beforeRefresh);
        Toast.makeText(activity, R.string.settings_webhook_saved_toast, Toast.LENGTH_SHORT).show();
        onChange.run();
        return true;
    }

    private void onClearClicked() {
        setFieldText("");
        error.setVisibility(View.GONE);
        if (KeepADBPreferences.isRegisterWebhookEnabled(activity)) {
            KeepADBRegisterClient.unregisterAndDisableAsync(activity);
            KeepADBPreferences.setRegisterWebhookEnabled(activity, false);
        }
        KeepADBPeriodicReport.cancel(activity);
        KeepADBPreferences.setRegisterWebhookUrl(activity, null);
        Toast.makeText(activity, R.string.settings_webhook_cleared_toast, Toast.LENGTH_SHORT).show();
        onChange.run();
    }
}
