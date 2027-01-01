package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.view.View;
import android.widget.Button;

/** #1467: walks the setup the way a user does, for tests that look at every page. */
final class SetupWalk {
    /** The pages of the purposes, each as the answers it cannot do without. */
    static final Object[][] ROUTES = {
            {SetupPage.HELP, SetupPage.HELP_COMPUTER, SetupGoal.PC, SetupDraft.Paired.NO,
                    SetupGoal.Session.TIMER, KeepADBTimer.Duration.MINUTES_30},
            {SetupGoal.REACHABLE},
            {SetupGoal.DEVELOP, SetupDraft.Paired.UNSURE},
            {SetupGoal.LOCAL_APP},
            {SetupGoal.AUTOMATE, SetupGoal.Integration.APP},
    };

    private SetupWalk() {
    }

    /** Takes each answer and goes on; null only goes on. {@code onPage} runs on every page seen. */
    static void take(OnboardingActivity setup, Runnable onPage, Object... answers) {
        onPage.run();
        for (Object answer : answers) {
            if (answer != null) {
                View view = setup.findViewById(R.id.onboarding_page_content).findViewWithTag(answer);
                assertNotNull(String.valueOf(answer), view);
                view.performClick();
            }
            if (!(answer instanceof SetupGoal || answer instanceof SetupPage)) {
                setup.findViewById(R.id.onboarding_next).performClick();
            }
            onPage.run();
        }
    }

    static void take(OnboardingActivity setup, Object... answers) {
        take(setup, () -> { }, answers);
    }

    /** One of the {@link #ROUTES} and then on with what is preselected, up to the result. */
    static void toResult(OnboardingActivity setup, Runnable onPage, Object... route) {
        take(setup, onPage, route);
        Button next = setup.findViewById(R.id.onboarding_next);
        String done = setup.getString(R.string.onboarding_done);
        for (int i = 0; i < 6 && !done.contentEquals(next.getText()); i++) take(setup, onPage, (Object) null);
        assertEquals(done, next.getText().toString());
    }
}
