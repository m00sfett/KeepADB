package de.hohnepeople.keepadb.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import de.hohnepeople.keepadb.R;

/**
 * #1464: a row that shows a setting and its current value and opens the page behind it. The value
 * sits at the end of the title line; when both do not fit there, it moves below the title. Both
 * widths are known after one measure of each child, so nothing is posted and no layout is
 * requested from inside the pass (as in {@link KeepADBWarningRow}).
 *
 * <p>TalkBack: one button that reads the title, then the value.
 */
public final class KeepADBValueRow extends ViewGroup {
    private final TextView title;
    private final TextView value;
    private final int gap;
    private boolean stacked;

    public KeepADBValueRow(Context context, CharSequence titleText, View.OnClickListener open) {
        super(context);
        gap = KeepADBUiKit.dp(context, 8);
        int padding = KeepADBUiKit.dp(context, 14);
        setPadding(padding, gap, padding, gap);
        setMinimumHeight(KeepADBUiKit.dp(context, 48));
        setBackgroundResource(R.drawable.ui_row);
        title = KeepADBUiKit.text(context, titleText.toString(), 16, R.color.ui_ink);
        value = KeepADBUiKit.text(context, "", 14, R.color.ui_mut);
        for (TextView child : new TextView[]{title, value}) {
            child.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(child);
        }
        setFocusable(true);
        setOnClickListener(open);
        setValue("");
    }

    public void setValue(CharSequence text) {
        value.setText(text);
        value.setVisibility(text.length() == 0 ? GONE : VISIBLE);
        setContentDescription(text.length() == 0 ? title.getText() : title.getText() + ", " + text);
    }

    /** Whether the last measure pass put the value below the title. */
    public boolean isStacked() {
        return stacked;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int room = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        boolean shown = value.getVisibility() != GONE;
        int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        title.measure(any, any);
        value.measure(any, any);
        stacked = shown && title.getMeasuredWidth() + gap + value.getMeasuredWidth() > room;
        int atMost = MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST);
        title.measure(atMost, any);
        value.measure(atMost, any);
        int content = !shown ? title.getMeasuredHeight()
                : stacked ? title.getMeasuredHeight() + value.getMeasuredHeight()
                : Math.max(title.getMeasuredHeight(), value.getMeasuredHeight());
        int height = Math.max(getSuggestedMinimumHeight(), content + getPaddingTop() + getPaddingBottom());
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int middle = getHeight() / 2;
        if (stacked) {
            int top = middle - (title.getMeasuredHeight() + value.getMeasuredHeight()) / 2;
            place(title, true, top);
            place(value, true, top + title.getMeasuredHeight());
        } else {
            place(title, true, middle - title.getMeasuredHeight() / 2);
            place(value, false, middle - value.getMeasuredHeight() / 2);
        }
    }

    /** Lays {@code child} out at the start or the end of the reading direction. */
    private void place(View child, boolean atStart, int top) {
        boolean left = atStart == (getLayoutDirection() == LAYOUT_DIRECTION_LTR);
        int x = left ? getPaddingLeft() : getWidth() - getPaddingRight() - child.getMeasuredWidth();
        child.layout(x, top, x + child.getMeasuredWidth(), top + child.getMeasuredHeight());
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }
}
