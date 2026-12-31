package de.hohnepeople.keepadb.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

import de.hohnepeople.keepadb.R;

/**
 * #1464: tabs in one row that scrolls sideways when the labels are long. The selected tab is bold
 * and underlined, so it does not depend on color. TalkBack hears "Tab" and the selected state.
 */
public final class KeepADBTabs extends HorizontalScrollView {
    /** What AndroidX uses to pass a role the framework has no class for; TalkBack reads it. */
    static final String ROLE_KEY = "AccessibilityNodeInfo.roleDescription";

    private final LinearLayout row;
    private int selected = -1;

    public KeepADBTabs(Context context, CharSequence[] labels, int selected, IntConsumer onSelected) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setFillViewport(true);
        row = new LinearLayout(context);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            TextView tab = tab(context, labels[i]);
            tab.setOnClickListener(v -> {
                if (index == this.selected) return;
                select(index);
                onSelected.accept(index);
            });
            row.addView(tab);
        }
        select(selected);
    }

    public int getSelected() {
        return selected;
    }

    public void select(int index) {
        selected = index;
        for (int i = 0; i < row.getChildCount(); i++) {
            TextView tab = (TextView) row.getChildAt(i);
            boolean chosen = i == index;
            tab.setSelected(chosen);
            tab.setTextColor(getContext().getColor(chosen ? R.color.ui_acc : R.color.ui_mut));
            tab.setTypeface(Typeface.DEFAULT, chosen ? Typeface.BOLD : Typeface.NORMAL);
            if (chosen) {
                post(() -> requestChildRectangleOnScreen(row, new android.graphics.Rect(
                        tab.getLeft(), tab.getTop(), tab.getRight(), tab.getBottom()), false));
            }
        }
    }

    private static TextView tab(Context context, CharSequence label) {
        TextView tab = KeepADBUiKit.text(context, label.toString(), 16, R.color.ui_mut);
        int padding = KeepADBUiKit.dp(context, 14);
        tab.setPadding(padding, 0, padding, 0);
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setMinHeight(KeepADBUiKit.dp(context, 48));
        tab.setMinWidth(KeepADBUiKit.dp(context, 48));
        tab.setBackgroundResource(R.drawable.ui_tab);
        tab.setFocusable(true);
        tab.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.getExtras().putCharSequence(ROLE_KEY,
                        host.getContext().getString(R.string.ui_role_tab));
            }
        });
        return tab;
    }
}
