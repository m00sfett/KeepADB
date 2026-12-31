package de.hohnepeople.keepadb.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import de.hohnepeople.keepadb.R;

/**
 * #1464: a row with a title, an optional {@link KeepADBInfoControl} and a switch. The whole row is
 * the touch target and the one switch TalkBack finds; only the info control is a stop of its own.
 */
public final class KeepADBSwitchRow extends LinearLayout {
    /** Told about a change by the user, never about {@link #setChecked}. */
    public interface Listener {
        void onSwitched(KeepADBSwitchRow row, boolean checked);
    }

    private final Switch toggle;

    public KeepADBSwitchRow(Context context, CharSequence titleText, Listener listener) {
        super(context);
        int padding = KeepADBUiKit.dp(context, 14);
        setPadding(padding, 0, padding, 0);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(KeepADBUiKit.dp(context, 48));
        setBackgroundResource(R.drawable.ui_row);
        TextView title = KeepADBUiKit.text(context, titleText.toString(), 16, R.color.ui_ink);
        title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        toggle = new Switch(context);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        toggle.setSaveEnabled(false); // the owner sets the stored value
        toggle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams end = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        end.setMarginStart(KeepADBUiKit.dp(context, 8));
        addView(toggle, end);
        setContentDescription(titleText);
        setFocusable(true);
        setOnClickListener(v -> {
            toggle.toggle();
            listener.onSwitched(this, toggle.isChecked());
        });
    }

    /** Puts {@code info} between the title and the switch. */
    public void setInfo(KeepADBInfoControl info) {
        addView(info, 1);
    }

    public boolean isChecked() {
        return toggle.isChecked();
    }

    public void setChecked(boolean checked) {
        toggle.setChecked(checked);
    }

    /** Disables the switch; the info control stays usable, it may say why. */
    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        toggle.setEnabled(enabled);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Switch.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(toggle.isChecked());
    }
}
