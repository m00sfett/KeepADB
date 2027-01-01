package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Supplier;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1359: feedback by email for users who cannot or do not want to use the website. It opens a
 * filled draft in the user's email app; KeepADB itself sends nothing.
 */
final class KeepADBMailFeedback {
    private static final String ADDRESS = "feedback@roteson.de";
    /** Far below the 1 MB that all running binder calls of the app share. */
    private static final int MAX_URI_LENGTH = 64 * 1024;
    private static final int MAX_EXTRA_LENGTH = 128 * 1024;

    private KeepADBMailFeedback() {}

    /** Adds the explanation, the email button and its message line at the end of a dialog. */
    static Button addTo(LinearLayout content, Activity activity, String subject,
            Supplier<String> body) {
        TextView hint = KeepADBUiKit.text(activity,
                activity.getString(R.string.feedback_mail_hint), 14, R.color.ui_mut);
        hint.setPadding(0, KeepADBUiKit.dp(activity, 12), 0, 0);
        content.addView(hint);
        // In the dialog, because Android 12 and newer cut a toast after two lines.
        TextView status = KeepADBUiKit.text(activity, "", 16, R.color.ui_ink);
        status.setPadding(0, KeepADBUiKit.dp(activity, 12), 0, 0);
        status.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setTextIsSelectable(true);
        status.setVisibility(View.GONE);
        Button button = KeepADBUiKit.actionButton(activity,
                activity.getString(R.string.feedback_mail_button), false,
                v -> open(activity, subject, body.get(), status), 8);
        content.addView(button);
        content.addView(status);
        return button;
    }

    private static void open(Activity activity, String subject, String body, TextView status) {
        status.setVisibility(View.GONE);
        String uri = "mailto:" + ADDRESS + "?subject=" + Uri.encode(subject);
        Intent mail;
        // RFC 6068: a line break in the body is %0D%0A.
        String full = uri + "&body=" + Uri.encode(body.replaceAll("\r\n|\r|\n", "\r\n"));
        if (full.length() <= MAX_URI_LENGTH) {
            mail = new Intent(Intent.ACTION_SENDTO, Uri.parse(full));
        } else if (body.length() <= MAX_EXTRA_LENGTH) {
            // An extra carries the text unencoded; in the address one character can take nine.
            mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + ADDRESS))
                    .putExtra(Intent.EXTRA_SUBJECT, subject)
                    .putExtra(Intent.EXTRA_TEXT, body);
        } else if (KeepADBClipboard.copy(activity, subject, body, true, R.string.webhook_copy_done)) {
            mail = new Intent(Intent.ACTION_SENDTO, Uri.parse(uri));
            show(status, activity.getString(R.string.webhook_copy_done));
        } else {
            show(status, activity.getString(R.string.feedback_copy_failed));
            return;
        }
        try {
            // ACTION_SENDTO with mailto: reaches email apps only. No chooser: it would hide that none exists.
            activity.startActivity(mail);
        } catch (RuntimeException e) {
            // No email app, a refused start or a failed binder call: the text must survive all of them.
            show(status, activity.getString(R.string.feedback_mail_no_app, ADDRESS));
        }
    }

    private static void show(TextView status, String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        // The line is the last one of a scrolling dialog.
        status.post(() -> status.requestRectangleOnScreen(
                new Rect(0, 0, status.getWidth(), status.getHeight())));
    }
}
