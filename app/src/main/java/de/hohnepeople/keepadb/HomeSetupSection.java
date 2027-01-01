package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.stream.Collectors;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1467: the card about the setup on Home: an unfinished one to continue or discard (E-6), or the
 * one-time shortcut offer after the first pairing (E-1). Nothing here switches Wifi-ADB.
 */
final class HomeSetupSection {
    private final Activity activity;
    private final ViewGroup container;
    private final Runnable onChanged;
    /** The text of the card that is shown; an unchanged card stays and keeps the focus. */
    private String shown = "";

    /**
     * @param container holds nothing but this section
     * @param onChanged told after a tap that changed the shortcuts or removed the card
     */
    HomeSetupSection(Activity activity, ViewGroup container, Runnable onChanged) {
        this.activity = activity;
        this.container = container;
        this.onChanged = onChanged;
    }

    void refresh() {
        SetupDraft draft = SetupDraft.load(activity);
        List<HomeShortcut> offer = draft == null ? SetupShortcutOffer.due(activity) : List.of();
        if (draft != null) {
            show(R.string.purpose_resume_title, activity.getString(R.string.purpose_resume_body,
                            activity.getString(draft.goal.titleRes)),
                    R.string.purpose_resume_action,
                    () -> activity.startActivity(OnboardingActivity.resumeIntent(activity)),
                    R.string.purpose_resume_discard, () -> {
                        SetupDraft.discard(activity);
                        KeepADBOnboarding.markCompleted(activity); // or the next start asks again
                    });
        } else if (!offer.isEmpty()) {
            String names = SetupShortcutOffer.after(activity).stream().map(shortcut -> activity.getString(shortcut.titleRes))
                    .collect(Collectors.joining(", "));
            show(R.string.purpose_offer_title,
                    activity.getString(R.string.purpose_offer_body, names),
                    R.string.purpose_offer_accept, () -> SetupShortcutOffer.accept(activity),
                    R.string.purpose_offer_decline, () -> SetupShortcutOffer.finish(activity));
        } else {
            shown = "";
            container.removeAllViews();
        }
    }

    private void show(int titleRes, String body, int acceptRes, Runnable accept, int declineRes,
                      Runnable decline) {
        if (body.equals(shown)) return;
        shown = body;
        container.removeAllViews();
        LinearLayout panel = OnboardingActionSteps.panel(activity);
        TextView title = KeepADBUiKit.condensed(activity, activity.getString(titleRes), 16, R.color.ui_ink);
        title.setAccessibilityHeading(true);
        panel.addView(title);
        panel.addView(KeepADBUiKit.text(activity, body, 14, R.color.ui_mut));
        panel.addView(button(acceptRes, true, accept));
        panel.addView(button(declineRes, false, decline));
        container.addView(panel);
    }

    private View button(int label, boolean primary, Runnable action) {
        return KeepADBUiKit.actionButton(activity, activity.getString(label), primary, v -> {
            action.run();
            onChanged.run();
        }, 8);
    }
}
