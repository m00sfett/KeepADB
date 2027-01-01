package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.Spanned;
import android.widget.CheckBox;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.util.ArrayList;
import java.util.Collections;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * Owns the diagnostics export and the feedback report dialog of {@link SettingsActivity}: the two
 * button bindings, the active dialog with its editable preview and the opt-in checkbox, and their
 * {@link Bundle} round-trip and dismiss-time cleanup.
 *
 * <p>Extracted by #698 as a pure refactor: no behavior, Bundle key, string resource or layout id
 * changed. What goes into a report body is still decided exclusively by {@link
 * KeepADBIssueReporter} (body and section builder), and what an export contains and how it is
 * redacted still decides exclusively {@link KeepADBDiagnostics#export} and {@link
 * KeepADBDiagnostics#exportForIssueReport}. This class adds no second path to either: the
 * diagnostics section enters the preview only through the opt-in checkbox's listener, and it
 * leaves the text again on un-check, on "Open feedback page" and on "Share" whenever the box is
 * not checked.
 *
 * <p>The checkbox state is set before its listener is attached when a dialog is restored: a
 * restored draft already is the user's text -- including a diagnostics section they kept -- so
 * restoring must neither build that section a second time nor read diagnostics at all.
 *
 * <p>{@link SettingsActivity} stays the screen composer and Android lifecycle owner: it creates one
 * instance in {@code onCreate} and calls {@link #restore} (onCreate), {@link #saveState}
 * (onSaveInstanceState) and {@link #destroy} (onDestroy). The reset-app dialog, although it sits
 * in the same card, stays entirely in the activity. Opening the feedback page goes through the
 * activity's own {@code openWebLink}, so a device without a browser is handled by the one shared
 * path (a toast instead of a crash) and not by a second copy of that handling here. A fresh
 * instance is created on every {@code onCreate}, so no dialog or view reference here survives a
 * real activity recreation.
 */
final class KeepADBDiagnosticsController {
    // Bundle keys of the issue report dialog (#698: owned here; value unchanged).
    static final String STATE_ISSUE_REPORT_SHOWING = "settings_issue_report_showing";
    static final String STATE_ISSUE_REPORT_DRAFT = "settings_issue_report_draft";
    static final String STATE_ISSUE_REPORT_TYPE = "settings_issue_report_type";
    private static final String STATE_SELECTION_START = "issue_report_selection_start";
    private static final String STATE_SELECTION_END = "issue_report_selection_end";
    private static final String STATE_FOCUS_PATH = "issue_report_focus_path";
    private static final String[] ISSUE_TYPES = {"bug", "translation", "suggestion", "other"};
    static final String STATE_ISSUE_REPORT_DIAGNOSTICS = "settings_issue_report_diagnostics";
    private static final String STATE_ISSUE_REPORT_SECTION_START =
            "settings_issue_report_section_start";
    private static final String STATE_ISSUE_REPORT_SECTION_END =
            "settings_issue_report_section_end";
    private static final String STATE_ISSUE_REPORT_SECTION = "settings_issue_report_section";
    /** #1359: span over the inserted diagnostics, so an edited heading cannot hide them. */
    private static final Object DIAGNOSTICS_MARK = new Object();

    private final Activity activity;
    private final Consumer<String> openWebLink;

    private AlertDialog activeIssueReportDialog;
    private EditText activeIssueReportPreview;
    private CheckBox activeIssueReportDiagnostics;
    private Spinner activeIssueReportType;
    /** The diagnostics generated for the current draft; kept after an opt-out to find leftovers. */
    private String diagnosticsSection;

    /**
     * Binds the export and the feedback report buttons; call from {@code SettingsActivity#onCreate}.
     *
     * @param openWebLink the activity's shared browser path ({@code SettingsActivity#openWebLink}),
     *         which already catches a missing browser.
     */
    KeepADBDiagnosticsController(Activity activity, Consumer<String> openWebLink) {
        this.activity = activity;
        this.openWebLink = openWebLink;

        activity.findViewById(R.id.settings_diagnostics_export)
                .setOnClickListener(v -> shareDiagnostics());
        activity.findViewById(R.id.settings_issue_report)
                .setOnClickListener(v -> showIssueReportDialog());
    }

    /** Call from {@code SettingsActivity#onCreate} with the incoming (possibly null) state. */
    void restore(Bundle savedInstanceState) {
        if (savedInstanceState == null
                || !savedInstanceState.getBoolean(STATE_ISSUE_REPORT_SHOWING, false)) {
            return;
        }
        String draftBody = savedInstanceState.getString(STATE_ISSUE_REPORT_DRAFT);
        boolean includeDiagnostics = savedInstanceState.getBoolean(
                STATE_ISSUE_REPORT_DIAGNOSTICS, false);
        diagnosticsSection = savedInstanceState.getString(STATE_ISSUE_REPORT_SECTION);
        showIssueReportDialog(draftBody, includeDiagnostics,
                savedInstanceState.getString(STATE_ISSUE_REPORT_TYPE, "bug"));
        markDiagnostics(activeIssueReportPreview,
                savedInstanceState.getInt(STATE_ISSUE_REPORT_SECTION_START, -1),
                savedInstanceState.getInt(STATE_ISSUE_REPORT_SECTION_END, -1));
        int start = savedInstanceState.getInt(STATE_SELECTION_START, -1);
        int end = savedInstanceState.getInt(STATE_SELECTION_END, -1);
        if (start >= 0 && end >= 0 && start <= activeIssueReportPreview.length()
                && end <= activeIssueReportPreview.length()) {
            activeIssueReportPreview.setSelection(start, end);
        }
        ArrayList<Integer> focusPath = savedInstanceState.getIntegerArrayList(STATE_FOCUS_PATH);
        AlertDialog restoredDialog = activeIssueReportDialog;
        restoredDialog.getWindow().getDecorView().post(() -> {
            if (activeIssueReportDialog == restoredDialog && restoredDialog.isShowing()) {
                restoreFocus(focusPath);
            }
        });
    }

    /** Call from {@code SettingsActivity#onSaveInstanceState}. */
    void saveState(Bundle outState) {
        if (activeIssueReportDialog != null && activeIssueReportDialog.isShowing()) {
            outState.putBoolean(STATE_ISSUE_REPORT_SHOWING, true);
            outState.putString(STATE_ISSUE_REPORT_DRAFT,
                    activeIssueReportPreview != null && activeIssueReportPreview.getText() != null
                            ? activeIssueReportPreview.getText().toString() : "");
            outState.putString(STATE_ISSUE_REPORT_SECTION, diagnosticsSection);
            if (activeIssueReportPreview != null) {
                outState.putInt(STATE_SELECTION_START, activeIssueReportPreview.getSelectionStart());
                outState.putInt(STATE_SELECTION_END, activeIssueReportPreview.getSelectionEnd());
                Editable text = activeIssueReportPreview.getText();
                outState.putInt(STATE_ISSUE_REPORT_SECTION_START,
                        text.getSpanStart(DIAGNOSTICS_MARK));
                outState.putInt(STATE_ISSUE_REPORT_SECTION_END, text.getSpanEnd(DIAGNOSTICS_MARK));
            }
            ArrayList<Integer> focusPath = focusPath();
            if (focusPath != null) outState.putIntegerArrayList(STATE_FOCUS_PATH, focusPath);
            outState.putString(STATE_ISSUE_REPORT_TYPE, selectedIssueType());
            outState.putBoolean(STATE_ISSUE_REPORT_DIAGNOSTICS,
                    activeIssueReportDiagnostics != null && activeIssueReportDiagnostics.isChecked());
        }
    }

    /** Call from {@code SettingsActivity#onDestroy} to dismiss a showing dialog and drop refs. */
    void destroy() {
        if (activeIssueReportDialog != null) {
            if (activeIssueReportDialog.isShowing()) {
                activeIssueReportDialog.dismiss();
            }
            activeIssueReportDialog = null;
        }
        activeIssueReportPreview = null;
        activeIssueReportDiagnostics = null;
        activeIssueReportType = null;
    }

    AlertDialog getActiveIssueReportDialog() {
        return activeIssueReportDialog;
    }

    private ArrayList<Integer> focusPath() {
        View root = activeIssueReportDialog.getWindow().getDecorView();
        View view = root.findFocus();
        if (view == null) return null;
        ArrayList<Integer> path = new ArrayList<>();
        while (view != root) {
            ViewParent parent = view.getParent();
            if (!(parent instanceof ViewGroup)) return null;
            path.add(((ViewGroup) parent).indexOfChild(view));
            view = (View) parent;
        }
        Collections.reverse(path);
        return path;
    }

    private void restoreFocus(ArrayList<Integer> path) {
        if (path == null) return;
        View view = activeIssueReportDialog.getWindow().getDecorView();
        for (int index : path) {
            if (!(view instanceof ViewGroup) || index < 0
                    || index >= ((ViewGroup) view).getChildCount()) return;
            view = ((ViewGroup) view).getChildAt(index);
        }
        view.requestFocusFromTouch();
    }

    View contextReportButton(int hint) {
        return OnboardingActionSteps.button(activity,
                activity.getString(R.string.settings_issue_report_button), false,
                v -> showContextReport(hint));
    }

    private void shareDiagnostics() {
        KeepADBDiagnostics.event(activity, "diagnostics_export", "settings", "requested",
                "share_sheet");
        String export = KeepADBDiagnostics.export(activity);
        // #904: while the app privacy switch is on (or the screen is hidden with the eye), the
        // export leaves the app with the host, port, BSSID and SSID redacted in full, like the
        // feedback report draft; "Show on this screen" does not lift that.
        if (KeepADBPrivacy.isExportRedacted(activity)) {
            export = KeepADBIssueReporter.redactDiagnostics(export);
        }
        Intent share = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT,
                        activity.getString(R.string.settings_diagnostics_export_subject))
                .putExtra(Intent.EXTRA_TEXT, export);
        activity.startActivity(Intent.createChooser(share,
                activity.getString(R.string.settings_diagnostics_export)));
    }

    private String selectedIssueType() {
        int position = activeIssueReportType == null ? 0
                : activeIssueReportType.getSelectedItemPosition();
        return position >= 0 && position < ISSUE_TYPES.length ? ISSUE_TYPES[position] : "other";
    }

    /** Copies a feedback text and says so; {@code false} after a visible failure. */
    static boolean copyDraft(Activity activity, String label, String body) {
        try {
            ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
            if (clipboard == null) throw new IllegalStateException("Clipboard unavailable");
            ClipData clip = ClipData.newPlainText(label, body);
            // Free text may contain private details: hide Android's clipboard preview.
            KeepADBClipboard.markSensitive(clip);
            clipboard.setPrimaryClip(clip);
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                Toast.makeText(activity, R.string.feedback_draft_copied, Toast.LENGTH_LONG).show();
            }
            return true;
        } catch (RuntimeException exception) {
            Toast.makeText(activity, R.string.feedback_copy_failed, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static void markDiagnostics(EditText preview, int start, int end) {
        if (start < 0 || end <= start || end > preview.length()) return;
        // Exclusive: what the user writes directly before or after the section is not part of it.
        preview.getText().setSpan(DIAGNOSTICS_MARK, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Removes the diagnostics by mark, by generated line and by heading. */
    private void removeDiagnostics(EditText preview, String diagnosticsTitle) {
        Editable text = preview.getText();
        String current = text.toString();
        String without = KeepADBIssueReporter.removeGeneratedDiagnostics(current,
                text.getSpanStart(DIAGNOSTICS_MARK), text.getSpanEnd(DIAGNOSTICS_MARK),
                diagnosticsSection);
        without = KeepADBIssueReporter.removeDiagnosticsSection(without, diagnosticsTitle);
        if (!without.equals(current)) preview.setText(without);
    }

    private void showIssueReportDialog() {
        diagnosticsSection = null;
        showIssueReportDialog(null, false, "bug");
    }

    void showContextReport(int hint) {
        diagnosticsSection = null;
        String body = KeepADBIssueReporter.buildBody(activity, false)
                + "\n\n" + activity.getString(hint);
        showIssueReportDialog(body, false, "bug");
    }

    private void showIssueReportDialog(String draftBody, boolean includeDiagnostics,
            String issueType) {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(padding, 0, padding, 0);

        TextView intro = new TextView(activity);
        intro.setText(R.string.settings_issue_report_dialog_message);
        intro.setTextSize(13);
        intro.setTextDirection(android.view.View.TEXT_DIRECTION_LOCALE);
        content.addView(intro);

        TextView typeLabel = new TextView(activity);
        typeLabel.setText(R.string.feedback_type);
        typeLabel.setTextDirection(android.view.View.TEXT_DIRECTION_LOCALE);
        content.addView(typeLabel);
        Spinner type = new Spinner(activity);
        type.setContentDescription(activity.getString(R.string.feedback_type));
        String[] labels = {activity.getString(R.string.feedback_type_bug),
                activity.getString(R.string.feedback_type_translation),
                activity.getString(R.string.feedback_type_suggestion),
                activity.getString(R.string.feedback_type_other)};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        type.setAdapter(adapter);
        for (int index = 0; index < ISSUE_TYPES.length; index++) {
            if (ISSUE_TYPES[index].equals(issueType)) type.setSelection(index);
        }
        content.addView(type);

        CheckBox diagnostics = new CheckBox(activity);
        diagnostics.setText(R.string.settings_issue_report_include_diagnostics);
        diagnostics.setTextDirection(android.view.View.TEXT_DIRECTION_LOCALE);
        diagnostics.setContentDescription(
                activity.getString(R.string.settings_issue_report_include_diagnostics));
        content.addView(diagnostics);

        ScrollView previewScroll = new ScrollView(activity);
        previewScroll.setFillViewport(true);
        previewScroll.setScrollbarFadingEnabled(false);
        LinearLayout.LayoutParams previewScrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (280 * activity.getResources().getDisplayMetrics().density));
        previewScrollParams.topMargin = (int) (8 * activity.getResources().getDisplayMetrics().density);
        previewScroll.setLayoutParams(previewScrollParams);

        EditText preview = new EditText(activity);
        preview.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        preview.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        preview.setTextSize(13);
        preview.setBackgroundResource(R.drawable.bg_input);
        preview.setPadding(padding, padding, padding, padding);
        preview.setHint(R.string.settings_issue_report_preview_hint);
        preview.setContentDescription(activity.getString(R.string.settings_issue_report_preview));
        // The whole dialog scrolls too, so a drag on the draft must stay with the draft.
        previewScroll.setNestedScrollingEnabled(true);
        previewScroll.addView(preview);
        content.addView(previewScroll);

        String withoutDiagnostics = KeepADBIssueReporter.buildBody(activity, false);
        String diagnosticsTitle = activity.getString(R.string.issue_report_diagnostics_section);
        preview.setText(withoutDiagnostics);
        if (draftBody != null) {
            preview.setText(draftBody);
        }
        if (includeDiagnostics) {
            diagnostics.setChecked(true);
        }
        diagnostics.setOnCheckedChangeListener((button, checked) -> {
            String current = preview.getText().toString();
            if (checked && preview.getText().getSpanStart(DIAGNOSTICS_MARK) < 0
                    && !KeepADBIssueReporter.containsDiagnosticsSection(current, diagnosticsTitle)) {
                if (diagnosticsSection == null) {
                    diagnosticsSection = KeepADBIssueReporter.buildDiagnosticsSection(activity);
                }
                String added = KeepADBIssueReporter.addDiagnosticsSection(current,
                        diagnosticsSection);
                preview.setText(added);
                int start = added.indexOf("\n\n" + diagnosticsSection);
                markDiagnostics(preview, start, start + added.length() - current.length());
            } else if (!checked) {
                removeDiagnostics(preview, diagnosticsTitle);
            }
        });

        KeepADBMailFeedback.addTo(content, activity,
                activity.getString(R.string.issue_report_title), () -> {
                    if (!diagnostics.isChecked()) removeDiagnostics(preview, diagnosticsTitle);
                    return preview.getText().toString();
                });
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.settings_issue_report_dialog_title)
                .setView(scroll)
                .setPositiveButton(R.string.settings_issue_report_open_feedback, null)
                .setNeutralButton(R.string.settings_issue_report_share, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        activeIssueReportDialog = dialog;
        activeIssueReportPreview = preview;
        activeIssueReportDiagnostics = diagnostics;
        activeIssueReportType = type;
        dialog.setOnDismissListener(d -> {
            if (activeIssueReportDialog == d) {
                activeIssueReportDialog = null;
                activeIssueReportPreview = null;
                activeIssueReportDiagnostics = null;
                activeIssueReportType = null;
            }
        });
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!diagnostics.isChecked()) removeDiagnostics(preview, diagnosticsTitle);
                if (!copyDraft(activity, activity.getString(R.string.issue_report_title),
                        preview.getText().toString())) {
                    return;
                }
                // Keep the editable draft available after returning, including browser failures.
                intro.setText(R.string.feedback_draft_copied);
                openWebLink.accept(KeepADBIssueReporter.buildFeedbackUrl(activity,
                        selectedIssueType()));
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (!diagnostics.isChecked()) removeDiagnostics(preview, diagnosticsTitle);
                String body = preview.getText().toString();
                Intent share = new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.issue_report_title))
                        .putExtra(Intent.EXTRA_TEXT, body);
                activity.startActivity(Intent.createChooser(
                        share, activity.getString(R.string.settings_issue_report_share)));
            });
        });
        dialog.show();
    }
}
