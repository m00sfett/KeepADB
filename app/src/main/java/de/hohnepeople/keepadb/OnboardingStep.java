package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.ViewGroup;

/**
 * One setting as a page of its own (#761), which warnings, notifications and the settings open. The
 * assistant ({@link OnboardingActivity}) owns the header and the buttons; a step owns its content
 * and what it may write.
 * A further step is one more subclass and one more line in {@link
 * OnboardingActivity#buildSteps}.
 *
 * <p>{@link #commit} writes only what the user changed (see {@link KeepADBOnboarding}), so leaving
 * a step with "Done" and no input is a no-op.
 */
abstract class OnboardingStep {
    final KeepADBOnboarding.Step id;
    final int titleRes;
    final int questionRes;

    OnboardingStep(KeepADBOnboarding.Step id, int titleRes, int questionRes) {
        this.id = id;
        this.titleRes = titleRes;
        this.questionRes = questionRes;
    }

    /**
     * Fills {@code content} from the stored settings (or, after a rotation, from the selection
     * handed to {@link #restoreState}). Called each time the step is shown.
     */
    abstract void build(Activity host, ViewGroup content);

    /** Writes the user's choice, if it differs from what {@link #build} loaded. Never throws on "no input". */
    abstract void commit(Context context);

    /**
     * #888: called on "Done" before {@link #commit}; false keeps the step open (a step that
     * applies typed input shows its own error).
     */
    boolean beforeNext() {
        return true;
    }

    /** The assistant came back to the front (a step that opens a system page re-reads its state here). */
    void onResume(Context context) {}

    /** The result of a permission dialog this step started: re-read the platform, trust no array. */
    void onPermissionResult(int requestCode) {}

    /**
     * The item of this step a deep link points at ({@link OnboardingActivity#EXTRA_FOCUS_ITEM}),
     * set before the step is built. A step with items brings that one into view; any other
     * ignores it.
     */
    void setFocusItem(String item) {}

    /** The assistant is going away: a step that shows a dialog of its own closes it here. */
    void onDestroy() {}

    /** The pending, not yet committed selection, so a rotation does not lose it. */
    void saveState(Bundle out) {}

    void restoreState(Bundle in) {}
}
