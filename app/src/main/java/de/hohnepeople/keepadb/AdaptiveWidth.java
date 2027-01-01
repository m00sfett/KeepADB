package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.content.res.Configuration;

/** Width available to text, shared by screens that change their column count. */
final class AdaptiveWidth {
    private AdaptiveWidth() {}

    static boolean twoColumns(int widthDp, float fontScale) {
        return widthDp / (fontScale > 0f ? fontScale : 1f) >= 600f;
    }

    static boolean twoColumns(Context context) {
        Configuration config = context.getResources().getConfiguration();
        return twoColumns(config.screenWidthDp, config.fontScale);
    }

    /** Android can keep an activity alive when a resize crosses only our scaled breakpoint. */
    static void watchWindow(Activity activity) {
        boolean wide = twoColumns(activity);
        View window = activity.getWindow().getDecorView();
        window.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (wide == twoColumns(activity)) return;
                view.removeOnLayoutChangeListener(this);
                view.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (wide != twoColumns(activity)) activity.recreate();
                    else view.addOnLayoutChangeListener(this);
                });
            }
        });
    }
}
