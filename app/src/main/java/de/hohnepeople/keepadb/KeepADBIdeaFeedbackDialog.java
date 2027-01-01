package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1358: the lightweight way to send an idea: one text field, no template, no diagnostics. The
 * text leaves the app only through the three buttons, and only as the user wrote it. The problem
 * report with its opt-in diagnostics stays in {@link KeepADBDiagnosticsController}.
 */
final class KeepADBIdeaFeedbackDialog {
    private static final String STATE_DRAFT = "settings_idea_feedback_draft";

    private final Activity activity;
    private final Consumer<String> openWebLink;
    private AlertDialog dialog;
    private EditText field;

    KeepADBIdeaFeedbackDialog(Activity activity, Consumer<String> openWebLink) {
        this.activity = activity;
        this.openWebLink = openWebLink;
        activity.findViewById(R.id.settings_general_feedback).setOnClickListener(v -> show(""));
    }

    /** Saves the unfinished text; a saved text also means that the dialog was open. */
    void save(Bundle outState) {
        if (dialog != null && dialog.isShowing()) {
            outState.putString(STATE_DRAFT, field.getText().toString());
        }
    }

    void restore(Bundle savedState) {
        String draft = savedState == null ? null : savedState.getString(STATE_DRAFT);
        if (draft != null) show(draft);
    }

    void close() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        field = null;
    }

    private void show(String draft) {
        close();
        int padding = KeepADBUiKit.dp(activity, 20);
        int gap = KeepADBUiKit.dp(activity, 12);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, gap, padding, 0);

        TextView message = KeepADBUiKit.text(activity,
                activity.getString(R.string.feedback_idea_message), 16, R.color.ui_ink);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(message);

        TextView label = KeepADBUiKit.text(activity,
                activity.getString(R.string.feedback_idea_label), 14, R.color.ui_mut);
        label.setPadding(0, gap, 0, gap / 2);
        content.addView(label);

        EditText input = new EditText(activity);
        input.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        input.setTextSize(16);
        input.setTextColor(activity.getColor(R.color.ui_ink));
        input.setBackgroundResource(R.drawable.bg_input);
        input.setPadding(gap, gap, gap, gap);
        input.setMinimumHeight(KeepADBUiKit.dp(activity, 120));
        input.setText(draft);
        input.setSelection(draft.length());
        content.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View mail = KeepADBMailFeedback.addTo(content, activity, () -> KeepADBMailFeedback.open(
                activity, activity.getString(R.string.app_name) + ": "
                        + activity.getString(R.string.feedback_idea_title),
                input.getText().toString()));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.feedback_idea_title)
                .setView(scroll)
                .setPositiveButton(R.string.settings_issue_report_open_feedback, null)
                .setNeutralButton(R.string.feedback_idea_share, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        field = input;
        // A tap beside the dialog must not throw the written text away.
        dialog.setCanceledOnTouchOutside(false);
        AlertDialog created = dialog;
        created.setOnDismissListener(d -> {
            if (dialog == d) {
                dialog = null;
                field = null;
            }
        });
        dialog.show();

        // Set after show(), so that a tap does not close the dialog and the text stays.
        View open = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        View share = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        open.setOnClickListener(v -> openFeedbackPage(input.getText().toString(), message));
        share.setOnClickListener(v -> share(input.getText().toString()));
        Runnable guard = () -> {
            boolean written = !input.getText().toString().trim().isEmpty();
            open.setEnabled(written);
            share.setEnabled(written);
            mail.setEnabled(written);
        };
        guard.run();
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                guard.run();
            }
        });
    }

    /** The website takes no text from the address, so the user pastes it there. */
    private void openFeedbackPage(String idea, TextView message) {
        if (!KeepADBDiagnosticsController.copyDraft(activity,
                activity.getString(R.string.feedback_idea_title), idea)) {
            return;
        }
        message.setText(R.string.feedback_draft_copied);
        // No version and no device: an idea carries only its type.
        openWebLink.accept(KeepADBIssueReporter.buildFeedbackUrl("suggestion", null, null));
    }

    private void share(String idea) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.feedback_idea_title))
                .putExtra(Intent.EXTRA_TEXT, idea);
        try {
            activity.startActivity(Intent.createChooser(send,
                    activity.getString(R.string.feedback_idea_share)));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // No share target; the dialog and its text stay.
        }
    }
}
