package de.hohnepeople.keepadb;

import android.content.Context;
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
}
