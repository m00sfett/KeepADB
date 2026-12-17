package de.hohnepeople.keepadb;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

/**
 * #1210: sensitive controls (Wifi-ADB and Keep-Alive switches, automation, network trust, fixed
 * port, settings import, plugin save) ignore touches that reached them through another app's
 * window, like {@code filterTouchesWhenObscured}. Unlike that attribute they do not fail silently:
 * the lift of such a touch shows a toast, so a user with a screen filter app knows why nothing
 * happened. Keyboard and accessibility clicks are not touches and stay unaffected.
 */
final class KeepADBTouchGuard {
    @SuppressLint("ClickableViewAccessibility") // vetoes obscured touches only; clicks stay normal
    private static final View.OnTouchListener GUARD = (view, event) -> {
        if ((event.getFlags() & MotionEvent.FLAG_WINDOW_IS_OBSCURED) == 0) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            Toast.makeText(view.getContext(), R.string.touch_obscured_ignored,
                    Toast.LENGTH_LONG).show();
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

    /** Shows {@code dialog} and guards its positive button, the one that applies the change. */
    static void showGuarded(AlertDialog dialog) {
        dialog.show();
        guard(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
    }
}
