package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * The button bar of the setup assistant: side by side on a normal display; stacked, full width,
 * "Next" on top, when the display is narrower than 360dp or the font is scaled to 1.3 or more (UX
 * concept 7.3): three buttons in a row would cut their labels.
 */
final class OnboardingBottomBar {
    private final Activity activity;
    private final LinearLayout pageRoot;
    private final Button backButton;
    private final Button secondaryButton;
    private final Button nextButton;
    private boolean stackedBar;
    /** #1335: the bar scrolls as the end of the page instead of being pinned below it. */
    private boolean barInPage;

    OnboardingBottomBar(Activity activity, LinearLayout pageRoot) {
        this.activity = activity;
        this.pageRoot = pageRoot;
        backButton = activity.findViewById(R.id.onboarding_back);
        secondaryButton = activity.findViewById(R.id.onboarding_secondary);
        nextButton = activity.findViewById(R.id.onboarding_next);
        arrange();
    }

    private void arrange() {
        Configuration config = activity.getResources().getConfiguration();
        stackedBar = config.screenWidthDp < 360 || config.fontScale >= 1.3f;
        // Below 480dp (compact height) the header and a pinned stacked bar leave no room to read.
        barInPage = stackedBar && config.screenHeightDp < 480;
        if (barInPage) {
            View bar = activity.findViewById(R.id.onboarding_bottom_bar);
            ((ViewGroup) bar.getParent()).removeView(bar);
            pageRoot.addView(bar);
            activity.findViewById(R.id.onboarding_bar_divider).setVisibility(View.GONE);
        }
    }

    void applyOrder() {
        LinearLayout bar = activity.findViewById(R.id.onboarding_bottom_bar);
        View spacer = activity.findViewById(R.id.onboarding_bar_spacer);
        // The buttons may sit in the pair row of an earlier arrangement; free them first.
        for (Button button : new Button[] {backButton, secondaryButton, nextButton}) {
            if (button.getParent() instanceof ViewGroup) {
                ((ViewGroup) button.getParent()).removeView(button);
            }
        }
        bar.removeAllViews();
        int barPadding = stackedBar ? dp(12) : dp(16);
        // In the page, its own padding already keeps the buttons off the other three edges.
        if (barInPage) bar.setPadding(0, barPadding, 0, 0);
        else bar.setPadding(barPadding, barPadding, barPadding, barPadding);
        if (stackedBar) {
            bar.setOrientation(LinearLayout.VERTICAL);
            addStacked(bar, nextButton, false);
            if (secondaryButton.getVisibility() == View.VISIBLE
                    && backButton.getVisibility() == View.VISIBLE) {
                // #791: "Skip" and "Back" share one row, so the bar takes two rows, not three
                // (at 200 % on 320 dp three full-width buttons filled 40 % of the screen).
                LinearLayout pair = new LinearLayout(activity);
                pair.setOrientation(LinearLayout.HORIZONTAL);
                pair.addView(backButton, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                second.setMarginStart(dp(8));
                pair.addView(secondaryButton, second);
                LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                row.topMargin = dp(8);
                bar.addView(pair, row);
            } else {
                addStacked(bar, secondaryButton, true);
                addStacked(bar, backButton, true);
            }
        } else {
            bar.setOrientation(LinearLayout.HORIZONTAL);
            for (Button button : new Button[] {backButton, secondaryButton, nextButton}) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (button == nextButton && secondaryButton.getVisibility() == View.VISIBLE) {
                    params.setMarginStart(dp(8));
                }
                if (button == backButton) {
                    bar.addView(button, params);
                    bar.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1f));
                } else {
                    bar.addView(button, params);
                }
            }
        }
    }

    private void addStacked(LinearLayout bar, Button button, boolean gapAbove) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (gapAbove) params.topMargin = dp(8);
        bar.addView(button, params);
    }

    private int dp(int value) {
        return KeepADBUiKit.dp(activity, value);
    }
}
