package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;

/** The Keep-Alive switch and its line on Home, split out of {@link MainActivity} (#1443). */
final class HomeKeepAliveSection {
    private final Activity activity;
    private final Switch toggle;
    private final TextView subtext;
    /** #1048: the subtext's tap target, built once instead of on every refresh. */
    private int subtextRipple;
    private View.AccessibilityDelegate buttonRole;

    HomeKeepAliveSection(Activity activity, Runnable refresh) {
        this.activity = activity;
        toggle = activity.findViewById(R.id.keep_alive_toggle);
        subtext = activity.findViewById(R.id.keep_alive_subtext);
        KeepADBTouchGuard.guard(toggle);
        // OnClick fires only for user interaction, unlike OnCheckedChanged during render().
        toggle.setOnClickListener(v -> {
            KeepADB.ToggleResult result = KeepAliveSwitch.apply(activity, toggle.isChecked());
            if (result != null && !result.isSuccess()) MainActivity.showToggleErrorToast(activity, result);
            refresh.run();
        });
    }

    void render(boolean configured) {
        toggle.setEnabled(configured);
        toggle.setChecked(KeepADBPreferences.isKeepAliveEnabled(activity));
        renderSubtext();
    }

    /**
     * #791 (UX concept 5.3): the Keep-Alive line names the protection level that decides where it
     * switches on, below what Keep-Alive does right now (#1443). While the force mode is on the
     * stored level would be misleading, so the line only says that.
     */
    private void renderSubtext() {
        String value = KeepADBSettingsValues.keepAliveValue(activity);
        boolean force = KeepADBForceMode.isActive(activity);
        String text = force ? value : value + " · " + activity.getString(
                R.string.networks_level, KeepADBForceNotice.levelLabel(activity));
        if (!android.text.TextUtils.equals(subtext.getText(), text)) subtext.setText(text);
        // #801: the line that names the level leads to where the level is shown (UX concept 5.3,
        // point 1). While the force mode is on the line names no level and is no tap target.
        if (force) {
            subtext.setOnClickListener(null);
            subtext.setClickable(false);
            subtext.setFocusable(false);
            subtext.setMinHeight(0);
            subtext.setGravity(Gravity.TOP | Gravity.START);
            subtext.setBackground(null);
            subtext.setCompoundDrawablesRelative(null, null, null, null);
            subtext.setAccessibilityDelegate(null);
            subtextRipple = 0;
        } else if (subtextRipple == 0) {
            // A tap target of at least 48 dp with press feedback and the chevron of the other
            // rows that lead on (UX concept 5.3, point 1; touch targets from 48 dp). #1048: set up
            // once per change into this state, not on every refresh.
            android.util.TypedValue ripple = new android.util.TypedValue();
            activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            subtextRipple = ripple.resourceId;
            subtext.setBackgroundResource(subtextRipple);
            subtext.setMinHeight((int) (48 * activity.getResources().getDisplayMetrics().density));
            subtext.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            subtext.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                    R.drawable.ic_chevron_right, 0);
            subtext.setFocusable(true);
            // #805: TalkBack announces a button, not a plain text; touch behaviour is unchanged.
            if (buttonRole == null) {
                buttonRole = new View.AccessibilityDelegate() {
                    @Override
                    public void onInitializeAccessibilityNodeInfo(View host,
                            android.view.accessibility.AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.setClassName(android.widget.Button.class.getName());
                    }
                };
            }
            subtext.setAccessibilityDelegate(buttonRole);
            // #959: the line leads to the protection level, now chosen on the Protection page.
            subtext.setOnClickListener(v -> activity.startActivity(
                    ProtectionActivity.levelIntent(activity)));
        }
    }
}
