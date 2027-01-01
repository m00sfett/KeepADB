package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.view.ViewGroup;

/** #1467: the instructions of the purpose "an app on this device", reopened from Home. */
final class SetupGuideStep extends OnboardingStep {
    SetupGuideStep() {
        super(KeepADBOnboarding.Step.APP_GUIDE, R.string.purpose_goal_local_title,
                R.string.purpose_guide_question);
    }

    @Override
    void build(Activity host, ViewGroup content) {
        SetupPages.addGuide(host, content);
    }

    @Override
    void commit(Context context) {
        // Nothing to choose here.
    }
}
