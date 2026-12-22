package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;

/** Puts keyboard and screen reader focus on the control a warning or entry link leads to. */
final class ReviewTargetFocus {
    private ReviewTargetFocus() {
    }

    /** Runs synchronously; callers scroll and post first, in the order their page needs. */
    static void request(View target) {
        target.setFocusable(true);
        Runnable focusTarget = () -> {
            target.requestFocusFromTouch();
            target.performAccessibilityAction(
                    AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        };
        focusTarget.run();
        // A window arriving in touch mode can clear an early focus request on Android 11.
        if (!target.hasWindowFocus()) {
            target.getViewTreeObserver().addOnWindowFocusChangeListener(
                    new ViewTreeObserver.OnWindowFocusChangeListener() {
                        @Override public void onWindowFocusChanged(boolean hasFocus) {
                            if (!hasFocus) return;
                            target.getViewTreeObserver().removeOnWindowFocusChangeListener(this);
                            focusTarget.run();
                        }
                    });
        }
    }
}
