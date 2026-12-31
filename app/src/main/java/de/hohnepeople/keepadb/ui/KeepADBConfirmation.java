package de.hohnepeople.keepadb.ui;

import android.app.AlertDialog;
import android.widget.Button;

import de.hohnepeople.keepadb.R;

/**
 * #1464: the look and the first focus of a dialog that asks before something risky. The caller
 * builds the dialog and names effect, scope and duration in it; Cancel is its negative button.
 */
public final class KeepADBConfirmation {
    private KeepADBConfirmation() {}

    /**
     * Shows {@code dialog}, marks the button that applies the change as risky and puts the focus of
     * a keyboard or remote on Cancel.
     */
    public static void show(AlertDialog dialog) {
        dialog.show();
        Button apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (apply != null) {
            apply.setTextColor(dialog.getContext().getColorStateList(R.color.ui_text_risky));
        }
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (cancel != null) {
            cancel.setFocusedByDefault(true); // no focus while touching; the first key press lands here
            cancel.requestFocus();
        }
    }
}
