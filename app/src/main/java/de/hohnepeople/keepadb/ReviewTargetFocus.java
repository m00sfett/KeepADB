package de.hohnepeople.keepadb;

import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;

/** Puts keyboard and screen reader focus on the control a warning or entry link leads to. */
final class ReviewTargetFocus {
    private ReviewTargetFocus() {
    }

    /** Only a TV remote needs to force directional navigation out of touch mode. */
    static void restoreInput(View target) {
        if (TelevisionUi.isTelevision(target.getContext())) {
            target.requestFocusFromTouch();
        } else if (!target.isInTouchMode()) {
            target.requestFocus();
        }
    }

    static void restoreAccessibility(View target) {
        // A newly attached window clears earlier accessibility focus when it becomes active.
        if (target.hasWindowFocus()) {
            focusForScreenReader(target);
            return;
        }
        ViewTreeObserver observer = target.getViewTreeObserver();
        // A refresh can replace a warning before the window becomes active.
        class PendingFocus implements ViewTreeObserver.OnWindowFocusChangeListener,
                View.OnAttachStateChangeListener, Runnable {
            void cancel() {
                if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(this);
                target.removeOnAttachStateChangeListener(this);
                target.removeCallbacks(this);
            }

            @Override public void onWindowFocusChanged(boolean active) {
                if (active) target.post(this);
            }

            @Override public void onViewAttachedToWindow(View view) {}

            @Override public void onViewDetachedFromWindow(View view) {
                cancel();
            }

            @Override public void run() {
                if (!target.hasWindowFocus()) return;
                cancel();
                focusForScreenReader(target);
            }
        }
        PendingFocus pending = new PendingFocus();
        target.addOnAttachStateChangeListener(pending);
        observer.addOnWindowFocusChangeListener(pending);
    }

    private static void focusForScreenReader(View target) {
        if (target.isShown()) target.performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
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
