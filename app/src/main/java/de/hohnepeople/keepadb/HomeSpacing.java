package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/** Keep the controls within reach when three or four warning cards precede them (H-1). */
final class HomeSpacing {
    private HomeSpacing() {}

    static void apply(Activity home, boolean compact) {
        View panel = home.findViewById(R.id.main_task_areas_panel);
        View well = (View) home.findViewById(R.id.status_summary).getParent();
        View hook = home.findViewById(R.id.home_webhook);
        ViewGroup shortcuts = home.findViewById(R.id.home_shortcuts);
        int width = home.getResources().getConfiguration().screenWidthDp;
        boolean roomy = width >= 390 && width < 600 && !compact;
        if (width < 600) {
            vertical(panel, roomy ? 12 : compact ? 4 : 7);
            margins(home.findViewById(R.id.task_areas_divider), roomy ? 6 : 2, roomy ? 12 : compact ? 2 : 7);
        }
        vertical(well, roomy ? 16 : compact ? 4 : 14);
        margins(well, compact ? 0 : 6, compact ? 0 : 4);
        vertical(hook, roomy ? 10 : compact ? 4 : 6);
        margins(hook, roomy ? 14 : compact ? 8 : 12, 0);
        margins(shortcuts, roomy ? 16 : compact ? 8 : 14, 0);
        if (shortcuts.getChildAt(0) instanceof LinearLayout line
                && line.getOrientation() == LinearLayout.HORIZONTAL) {
            for (int i = 0; i < line.getChildCount(); i++) {
                if (line.getChildAt(i) instanceof Button tile) {
                    vertical(tile, roomy ? 18 : compact ? 8 : 14);
                    int gap = KeepADBUiKit.dp(home, compact ? 4 : 8);
                    if (tile.getCompoundDrawablePadding() != gap) tile.setCompoundDrawablePadding(gap);
                }
            }
        }
    }

    private static void vertical(View view, int value) {
        int px = KeepADBUiKit.dp(view.getContext(), value);
        view.setPadding(view.getPaddingLeft(), px, view.getPaddingRight(), px);
    }

    private static void margins(View view, int top, int bottom) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        int before = KeepADBUiKit.dp(view.getContext(), top);
        int after = KeepADBUiKit.dp(view.getContext(), bottom);
        if (params.topMargin == before && params.bottomMargin == after) return;
        params.topMargin = before;
        params.bottomMargin = after;
        view.setLayoutParams(params);
    }
}
