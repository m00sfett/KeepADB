package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1359: feedback by email for users who cannot or do not want to use the website. It opens a
 * filled draft in the user's email app; KeepADB itself sends nothing.
 */
final class KeepADBMailFeedback {
    private static final String ADDRESS = "feedback@roteson.de";

    private KeepADBMailFeedback() {}

    /** Adds the explanation and the email button at the end of a feedback dialog. */
    static Button addTo(LinearLayout content, Activity activity, Runnable onTap) {
        TextView hint = KeepADBUiKit.text(activity,
                activity.getString(R.string.feedback_mail_hint), 14, R.color.ui_mut);
        hint.setPadding(0, KeepADBUiKit.dp(activity, 12), 0, 0);
        content.addView(hint);
        Button button = KeepADBUiKit.actionButton(activity,
                activity.getString(R.string.feedback_mail_button), false, v -> onTap.run(), 8);
        content.addView(button);
        return button;
    }

    static void open(Activity activity, String subject, String body) {
        // ACTION_SENDTO with mailto: reaches email apps only. No chooser: it would hide that none exists.
        Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + ADDRESS
                + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body)));
        try {
            activity.startActivity(mail);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, activity.getString(R.string.feedback_mail_no_app, ADDRESS),
                    Toast.LENGTH_LONG).show();
        }
    }
}
