package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

/** Device role and directional focus for Android TV surfaces (#1451). */
final class TelevisionUi {
    private TelevisionUi() {}

    static boolean isTelevision(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_TELEVISION;
    }

    /** Move to the first actionable control without invoking it. */
    static boolean focusFirstControl(View view) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view.isEnabled() && (view.isClickable() || view instanceof EditText)
                && view.requestFocusFromTouch()) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (focusFirstControl(group.getChildAt(i))) return true;
            }
        }
        return false;
    }
}
