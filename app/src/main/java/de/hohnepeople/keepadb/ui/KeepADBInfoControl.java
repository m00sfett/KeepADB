package de.hohnepeople.keepadb.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageButton;

import de.hohnepeople.keepadb.R;

/**
 * #1464: opens and closes the help text below a row. The controls of one page share a
 * {@link Page}, so opening one closes the other. TalkBack hears "Details about ..." and whether
 * the help is open.
 */
public final class KeepADBInfoControl extends ImageButton {
    /** The one open help text of a page. */
    public static final class Page {
        private KeepADBInfoControl open;
    }

    private View help;
    private Page page;

    public KeepADBInfoControl(Context context, CharSequence rowTitle, View help, Page page) {
        this(context, null);
        setRowTitle(rowTitle);
        bind(help, page);
    }

    /** From a layout: {@link #bind} and {@link #setRowTitle} complete it. */
    public KeepADBInfoControl(Context context, AttributeSet attrs) {
        super(context, attrs);
        int size = KeepADBUiKit.dp(context, 48);
        setMinimumWidth(size);
        setMinimumHeight(size);
        setImageResource(R.drawable.ic_info);
        setBackgroundResource(R.drawable.ui_row);
    }

    public void bind(View help, Page page) {
        this.help = help;
        this.page = page;
        setOnClickListener(v -> setExpanded(!isExpanded()));
        show(false);
    }

    public void setRowTitle(CharSequence rowTitle) {
        setContentDescription(getContext().getString(R.string.ui_info_details, rowTitle));
    }

    public boolean isExpanded() {
        return page != null && page.open == this;
    }

    public void setExpanded(boolean expanded) {
        if (expanded == isExpanded()) return;
        if (expanded && page.open != null) page.open.show(false);
        page.open = expanded ? this : null;
        show(expanded);
    }

    private void show(boolean expanded) {
        help.setVisibility(expanded ? View.VISIBLE : View.GONE);
        setStateDescription(getContext().getString(expanded
                ? R.string.card_state_expanded : R.string.card_state_collapsed));
    }
}
