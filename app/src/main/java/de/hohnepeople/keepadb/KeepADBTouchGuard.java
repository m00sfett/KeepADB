package de.hohnepeople.keepadb;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import de.hohnepeople.keepadb.ui.KeepADBConfirmation;

/**
 * #1210: sensitive controls (those that change Wifi-ADB state or weaken a protection, and the
 * buttons that confirm such a change) ignore touches that reached them through another app's
 * window, like {@code filterTouchesWhenObscured}. Unlike that attribute they do not fail silently:
 * the lift of such a touch shows a toast, so a user with a screen filter app knows why nothing
 * happened. Keyboard and accessibility clicks are not touches and stay unaffected.
 */
final class KeepADBTouchGuard {
    private static Toast toast; // UI thread only

    @SuppressLint("ClickableViewAccessibility") // vetoes obscured touches only; clicks stay normal
    private static final View.OnTouchListener GUARD = (view, event) -> {
        if ((event.getFlags() & MotionEvent.FLAG_WINDOW_IS_OBSCURED) == 0
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            return false; // a cancel clears the pressed state and never clicks
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            // A burst of obscured taps replaces the hint instead of queueing one toast per tap.
            if (toast != null) toast.cancel();
            toast = Toast.makeText(view.getContext().getApplicationContext(),
                    R.string.touch_obscured_ignored, Toast.LENGTH_LONG);
            toast.show();
        }
        return true;
    };

    private KeepADBTouchGuard() {}

    /** Guards {@code views}; null entries are skipped. */
    @SuppressLint("ClickableViewAccessibility")
    static void guard(View... views) {
        for (View view : views) {
            if (view != null) view.setOnTouchListener(GUARD);
        }
    }

    /**
     * Shows {@code dialog} as a {@link KeepADBConfirmation} and guards its positive button, the one
     * that applies the change.
     */
    static void showGuarded(AlertDialog dialog) {
        KeepADBConfirmation.show(dialog);
        guard(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
    }
}
