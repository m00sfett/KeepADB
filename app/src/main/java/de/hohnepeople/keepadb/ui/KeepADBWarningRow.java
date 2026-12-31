package de.hohnepeople.keepadb.ui;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Build;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import de.hohnepeople.keepadb.R;

/**
 * #963: the collapsed row of a home warning: icon, title with a small chevron, the action button
 * and the close button on one line of at least 48dp. A tap on the row (not on one of the two
 * buttons) opens and closes the explanation below it; this view only draws the row and reports
 * the tap, the card around it owns the explanation.
 *
 * <p>Its four children come in this order: icon, title ({@link TextView}), action, close (and, optionally, the explanation, see below). The
 * title takes what is left and may use two lines next to the action. When it would need more
 * (large font, long translation) the action moves to its own line below the title, start-aligned
 * with it, instead of squeezing or clipping the title, and also when the room next to the action
 * would break a word in two (#1090; the title additionally hyphenates when even the full width is
 * too narrow for a long word). That is decided in {@link #onMeasure}
 * from the measured line count of the title: the title is measured once next to the action and,
 * only if {@link #stackAction} says so, once more with the full width. Nothing is posted and no
 * layout is requested from inside the pass, so there is no layout loop.
 *
 * <p>An optional fifth child is the explanation that opens below the row (#963): while it is
 * shown it sits below the title line, and when the action is stacked it sits <em>between</em> the
 * title and the action, so the explanation reads before the button it explains. The explanation
 * belongs to the row only for the geometry: a tap on it is not a tap on the row (it neither
 * toggles nor draws the press feedback), and its text is a focus target of its own for TalkBack
 * (the layouts mark it focusable), since a focusable row hides plain text inside it.
 *
 * <p>TalkBack: the row is one focus target announced as a button, its label is the title (see
 * {@link #setTitle}) and its state "Collapsed" or "Expanded" (the {@code card_state_*} strings);
 * the action and close buttons stay separate focus targets.
 */
public class KeepADBWarningRow extends ViewGroup {
    /** Lines the title may use next to the action button before the action moves below it. */
    static final int MAX_INLINE_TITLE_LINES = 2;
    /** Gap between the title and the action when the action sits below it, in dp. */
    private static final int STACKED_GAP_DP = 4;
    /** Gap between the title/action line and the open explanation below it when the action is inline, in dp. */
    private static final int INLINE_DETAILS_GAP_DP = 4;

    private boolean stacked;
    private boolean expanded;
    private boolean expandable = true;

    public KeepADBWarningRow(Context context) {
        this(context, null);
    }

    public KeepADBWarningRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClickable(true);
        setFocusable(true);
        renderState();
    }

    /**
     * The decision: the action goes below the title when the title needs more than two lines
     * next to it. Pure, so it is testable with injected line counts where the test runtime cannot
     * measure text.
     */
    static boolean stackAction(int titleLinesNextToAction, boolean actionShown) {
        return actionShown && titleLinesNextToAction > MAX_INLINE_TITLE_LINES;
    }

    /**
     * #1090: whether a line of {@code text} ends where the locale's line-break rules allow no
     * break, i.e. inside a word because the room is too narrow for it. CJK and Thai break between
     * characters without spaces; {@link java.text.BreakIterator} knows those boundaries.
     * {@code lineEnds} are the end offsets of the lines; the last one is the end of the text and
     * never counts. Pure, for the same reason as {@link #stackAction}.
     */
    static boolean breaksWord(CharSequence text, int[] lineEnds, java.util.Locale locale) {
        java.text.BreakIterator lines = java.text.BreakIterator.getLineInstance(locale);
        lines.setText(text.toString());
        for (int i = 0; i < lineEnds.length - 1; i++) {
            int end = lineEnds[i];
            if (end <= 0 || end >= text.length()) continue;
            if (!lines.isBoundary(end)) return true;
        }
        return false;
    }

    private static boolean titleBreaksWord(TextView title) {
        android.text.Layout layout = title.getLayout();
        if (layout == null) return false;
        int[] ends = new int[layout.getLineCount()];
        for (int i = 0; i < ends.length; i++) ends[i] = layout.getLineEnd(i);
        return breaksWord(layout.getText(), ends, title.getTextLocale());
    }

    /** Whether the last measure pass put the action below the title. */
    public boolean isActionStacked() {
        return stacked;
    }

    public boolean isExpanded() {
        return expanded;
    }

    /**
     * Shows the title and uses {@code description} as the row's label, so a title with a styled
     * second line ("Active until 14:30") reads as plain text.
     */
    public void setTitle(CharSequence text, CharSequence description) {
        TextView title = title();
        if (!TextUtils.equals(title.getText(), text)) title.setText(text);
        if (!TextUtils.equals(getContentDescription(), description)) setContentDescription(description);
    }

    /** Episodes already spoken by this process; a recreated or redrawn row must stay silent. */
    private static final Set<String> ANNOUNCED = new HashSet<>();

    private Map<String, String> episodes = Map.of();
    private boolean preparingRegion;

    private final AccessibilityManager.AccessibilityStateChangeListener stateListener =
            enabled -> announcePending();
    private final AccessibilityManager.TouchExplorationStateChangeListener touchListener =
            enabled -> announcePending();
    /** Created on API 33+ only, where the interface exists. */
    private AccessibilityManager.AccessibilityServicesStateChangeListener servicesListener;

    /**
     * #1464: speaks the warning once, without interrupting, when {@code episodes} holds one that
     * was not spoken yet. Each comes with the words that name it after the title, or "" when the
     * title says it all. What nobody could hear stays unspoken until a screen reader is turned
     * on, the next redraw or the return to the screen. This is the only live region of the card:
     * a second one on the explanation would have TalkBack speak the same news twice.
     */
    public void announceOnce(Map<String, String> episodes) {
        this.episodes = episodes;
        // Posted: on the first draw of a screen the row is not attached yet and could not speak.
        post(this::announcePending);
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) announcePending();
    }

    /**
     * A reader can be turned on over the focused screen (volume keys), while another service
     * already keeps accessibility itself on. API 33 reports every service; before that, Explore
     * by touch, which TalkBack turns on once it is connected, is the only such signal.
     * shortcut: a reader without Explore by touch on API 30 to 32 may be heard only at the next
     * redraw or return, until minSdk is 33.
     */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        AccessibilityManager manager = accessibilityManager();
        manager.addAccessibilityStateChangeListener(stateListener);
        manager.addTouchExplorationStateChangeListener(touchListener);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            servicesListener = changed -> announcePending();
            manager.addAccessibilityServicesStateChangeListener(servicesListener);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        AccessibilityManager manager = accessibilityManager();
        manager.removeAccessibilityStateChangeListener(stateListener);
        manager.removeTouchExplorationStateChangeListener(touchListener);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.removeAccessibilityServicesStateChangeListener(servicesListener);
        }
        super.onDetachedFromWindow();
    }

    private void announcePending() {
        CharSequence label = getContentDescription();
        if (label == null || ANNOUNCED.containsAll(episodes.keySet()) || !isShown()
                || !hasWindowFocus() || !isScreenReaderOn()) return;
        StringBuilder news = new StringBuilder(label);
        episodes.forEach((episode, name) -> {
            if (ANNOUNCED.add(episode) && !name.isEmpty()) news.append(", ").append(name);
        });
        // The live region is the icon: it has no content of its own that a redraw could change,
        // and inside the tappable row it is no extra stop. Turning it on sends the one update.
        View region = getChildAt(0);
        preparingRegion = true;
        region.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_NONE);
        region.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        region.setContentDescription(news);
        preparingRegion = false;
        region.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    /** Android reports each preparing step, too; TalkBack would read the warning twice. */
    @Override
    public void notifySubtreeAccessibilityStateChanged(View child, View source, int changeType) {
        if (!preparingRegion) super.notifySubtreeAccessibilityStateChanged(child, source, changeType);
    }

    /** Password managers and automation apps also turn accessibility on, but read nothing out. */
    private boolean isScreenReaderOn() {
        AccessibilityManager manager = accessibilityManager();
        return manager.isEnabled() && !manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_SPOKEN
                        | AccessibilityServiceInfo.FEEDBACK_BRAILLE).isEmpty();
    }

    private AccessibilityManager accessibilityManager() {
        return getContext().getSystemService(AccessibilityManager.class);
    }

    public void setExpanded(boolean value) {
        if (expanded == value) return;
        expanded = value;
        renderState();
    }

    /**
     * A row that does not open anything (the list of security reasons reuses the card): no
     * chevron, no tap target, no state.
     */
    public void setExpandable(boolean value) {
        expandable = value;
        setClickable(value);
        setFocusable(value);
        renderState();
    }

    private void renderState() {
        if (getChildCount() > 1) {
            TextView title = title();
            title.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                    !expandable ? 0 : expanded ? R.drawable.ic_expand_less : R.drawable.ic_expand_more, 0);
        }
        setStateDescription(!expandable ? null : getContext().getString(expanded
                ? R.string.card_state_expanded : R.string.card_state_collapsed));
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        renderState();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    private TextView title() {
        return (TextView) getChildAt(1);
    }

    /** The explanation below the row, or null when this row has none (a fifth child). */
    private View details() {
        return getChildCount() > 4 ? getChildAt(4) : null;
    }

    private boolean detailsShown() {
        View details = details();
        return details != null && details.getVisibility() != GONE;
    }

    /** A tap on the explanation is no tap on the row: it neither opens nor closes anything. */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (detailsShown()) {
            View details = details();
            if (event.getY() >= details.getTop() && event.getY() < details.getBottom()) {
                return false;
            }
        }
        return super.onTouchEvent(event);
    }

    /** The press feedback belongs to the header (and the stacked action line), not the explanation. */
    @Override
    public void onDrawForeground(Canvas canvas) {
        if (!detailsShown()) {
            super.onDrawForeground(canvas);
            return;
        }
        View details = details();
        canvas.save();
        canvas.clipOutRect(details.getLeft(), details.getTop(), details.getRight(), details.getBottom());
        super.onDrawForeground(canvas);
        canvas.restore();
    }

    // ---- Measure and layout -----------------------------------------------------------------------

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        View icon = getChildAt(0);
        TextView title = title();
        View action = getChildAt(2);
        View close = getChildAt(3);
        boolean actionShown = action.getVisibility() != GONE;

        int widthMode = MeasureSpec.getMode(widthSpec);
        int width = MeasureSpec.getSize(widthSpec);
        int available = widthMode == MeasureSpec.UNSPECIFIED ? dp(1000)
                : Math.max(0, width - getPaddingLeft() - getPaddingRight());

        measureFree(icon, available);
        measureFree(close, available);
        if (actionShown) measureFree(action, available);
        int iconWidth = outerWidth(icon);
        int closeWidth = outerWidth(close);
        int actionWidth = actionShown ? outerWidth(action) : 0;

        measureTitle(title, available - iconWidth - closeWidth - actionWidth);
        // #1090: also when the narrow room next to the action would split a word.
        stacked = stackAction(title.getLineCount(), actionShown) || (actionShown && titleBreaksWord(title));
        if (stacked) measureTitle(title, available - iconWidth - closeWidth);

        int detailsHeight = 0;
        if (detailsShown()) {
            measureDetails(details(), available);
            detailsHeight = outerHeight(details());
            // The inline action's bottom edge must not touch the explanation's first line.
            if (!stacked && actionShown) detailsHeight += dp(INLINE_DETAILS_GAP_DP);
        }

        int inner;
        if (stacked) {
            int first = Math.max(getSuggestedMinimumHeight(),
                    Math.max(outerHeight(icon), Math.max(outerHeight(title), outerHeight(close))));
            // The explanation sits between the title and the action.
            inner = first + detailsHeight + dp(STACKED_GAP_DP) + outerHeight(action);
        } else {
            inner = Math.max(getSuggestedMinimumHeight(), Math.max(outerHeight(icon),
                    Math.max(outerHeight(title), Math.max(outerHeight(close),
                            actionShown ? outerHeight(action) : 0)))) + detailsHeight;
        }
        int measuredWidth = widthMode == MeasureSpec.EXACTLY ? width
                : Math.min(width, available + getPaddingLeft() + getPaddingRight());
        setMeasuredDimension(measuredWidth,
                resolveSize(inner + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        View icon = getChildAt(0);
        TextView title = title();
        View action = getChildAt(2);
        View close = getChildAt(3);
        boolean actionShown = action.getVisibility() != GONE;
        int total = right - left;
        int innerTop = getPaddingTop();
        boolean detailsShown = detailsShown();
        int detailsHeight = detailsShown ? outerHeight(details()) : 0;
        int inlineGap = detailsShown && !stacked && actionShown ? dp(INLINE_DETAILS_GAP_DP) : 0;
        int innerHeight = bottom - top - getPaddingTop() - getPaddingBottom();
        int start = getPaddingLeft();
        int end = total - getPaddingRight();

        // Everything below is positioned from the start edge (or the end edge) in a left-to-right
        // frame; place() mirrors it for a right-to-left layout.
        int closeX = end - outerWidth(close);
        int titleX = start + outerWidth(icon);
        if (!stacked) {
            // The header line, then the explanation (if shown) below it.
            int header = innerHeight - detailsHeight - inlineGap;
            place(icon, start, innerTop + centered(header, outerHeight(icon)), total);
            place(title, titleX, innerTop + centered(header, outerHeight(title)), total);
            if (actionShown) {
                int actionX = closeX - outerWidth(action);
                place(action, actionX, innerTop + centered(header, outerHeight(action)), total);
            }
            place(close, closeX, innerTop + centered(header, outerHeight(close)), total);
            if (detailsShown) place(details(), start, innerTop + header + inlineGap, total);
        } else {
            int first = innerHeight - detailsHeight - outerHeight(action) - dp(STACKED_GAP_DP);
            int titleY = innerTop + centered(first, outerHeight(title));
            // The icon sits on the first line of the title, the close button at the top.
            int iconY = titleY + Math.max(0, (title.getLineHeight() - icon.getMeasuredHeight()) / 2);
            place(icon, start, iconY, total);
            place(title, titleX, titleY, total);
            place(close, closeX, innerTop, total);
            // Below the title, start-aligned with its text (the action's own start margin is for
            // the inline position next to the close button and does not apply here).
            MarginLayoutParams titleParams = (MarginLayoutParams) title.getLayoutParams();
            MarginLayoutParams actionParams = (MarginLayoutParams) action.getLayoutParams();
            // Title, then the explanation (if shown), then the action.
            if (detailsShown) place(details(), start, innerTop + first, total);
            place(action, titleX + titleParams.getMarginStart() - actionParams.getMarginStart(),
                    innerTop + first + detailsHeight + dp(STACKED_GAP_DP), total);
        }
    }

    private void measureFree(View child, int available) {
        MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
        int widthSpec = getChildMeasureSpec(
                MeasureSpec.makeMeasureSpec(Math.max(0, available - lp.getMarginStart() - lp.getMarginEnd()),
                        MeasureSpec.AT_MOST), 0, lp.width);
        int heightSpec = getChildMeasureSpec(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                0, lp.height);
        child.measure(widthSpec, heightSpec);
    }

    /** The explanation takes the width left of its margins and its own height. */
    private void measureDetails(View details, int available) {
        MarginLayoutParams lp = (MarginLayoutParams) details.getLayoutParams();
        int room = Math.max(0, available - lp.getMarginStart() - lp.getMarginEnd());
        details.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY),
                getChildMeasureSpec(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0, lp.height));
    }

    private void measureTitle(TextView title, int available) {
        MarginLayoutParams lp = (MarginLayoutParams) title.getLayoutParams();
        int room = Math.max(0, available - lp.getMarginStart() - lp.getMarginEnd());
        // #1339: a width measured before is answered from View's measure cache, which leaves the text
        // layout of the other width in place, and onMeasure decides from that layout's lines.
        title.forceLayout();
        title.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    private void place(View child, int logicalStart, int top, int total) {
        MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
        int width = child.getMeasuredWidth();
        int x = logicalStart + lp.getMarginStart();
        int y = top + lp.topMargin;
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = total - x - width;
        child.layout(x, y, x + width, y + child.getMeasuredHeight());
    }

    private static int centered(int room, int size) {
        return Math.max(0, (room - size) / 2);
    }

    private static int outerWidth(View child) {
        MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
        return child.getMeasuredWidth() + lp.getMarginStart() + lp.getMarginEnd();
    }

    private static int outerHeight(View child) {
        MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
        return child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
    }

    private int dp(int value) {
        return KeepADBUiKit.dp(getContext(), value);
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams p) {
        return new MarginLayoutParams(p);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams p) {
        return p instanceof MarginLayoutParams;
    }
}
