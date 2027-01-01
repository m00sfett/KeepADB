package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** Arranges the existing Home task areas without changing their state. */
final class AdaptiveHome {
    private AdaptiveHome() {}

    static void configure(Activity activity, boolean wide) {
        LinearLayout panel = activity.findViewById(R.id.main_task_areas_panel);
        View first = activity.findViewById(R.id.panel_adb_column);
        View second = activity.findViewById(R.id.panel_keep_alive_column);
        View divider = activity.findViewById(R.id.task_areas_divider);
        View content = activity.findViewById(R.id.main_content_container);
        if (wide && content != null) {
            ViewGroup.LayoutParams params = content.getLayoutParams();
            if (params.width > 0) {
                int minimum = Math.round(600 * activity.getResources().getConfiguration().fontScale
                        * activity.getResources().getDisplayMetrics().density);
                params.width = Math.max(params.width, minimum);
                content.setLayoutParams(params);
            }
        }
        panel.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        panel.setBaselineAligned(false);
        first.setLayoutParams(column(wide));
        second.setLayoutParams(column(wide));
        int gap = Math.round(activity.getResources().getDisplayMetrics().density * (wide ? 16 : 2));
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(
                wide ? 1 : ViewGroup.LayoutParams.MATCH_PARENT,
                wide ? ViewGroup.LayoutParams.MATCH_PARENT : 1);
        if (wide) {
            line.setMarginStart(gap);
            line.setMarginEnd(gap);
        } else {
            line.topMargin = gap;
            line.bottomMargin = gap;
        }
        divider.setLayoutParams(line);
    }

    private static LinearLayout.LayoutParams column(boolean wide) {
        return new LinearLayout.LayoutParams(wide ? 0 : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, wide ? 1f : 0f);
    }
}
