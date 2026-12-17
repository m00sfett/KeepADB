package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

/** #1210: guarded controls ignore touches through an overlay and say so; others are unaffected. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBTouchGuardTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    @Test
    public void anObscuredTapOnAGuardedViewIsIgnoredWithAToast() {
        int[] clicks = {0};
        ActivityController<android.app.Activity> host =
                Robolectric.buildActivity(android.app.Activity.class).setup();
        Button button = new Button(host.get());
        host.get().setContentView(button);
        button.setOnClickListener(v -> clicks[0]++);
        KeepADBTouchGuard.guard(button);

        tap(button, true);
        assertEquals(0, clicks[0]);
        assertEquals(context.getString(R.string.touch_obscured_ignored), ShadowToast.getTextOfLatestToast());

        ShadowToast.reset();
        tap(button, false);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("a clear tap still clicks", 1, clicks[0]);
        assertNull(ShadowToast.getLatestToast());
    }

    @Test
    public void theMainSwitchesAndTheAutomationSwitchAreGuarded() {
        ActivityController<MainActivity> main = Robolectric.buildActivity(MainActivity.class,
                new android.content.Intent(context, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_SKIP_ASSISTANT_ONCE, true)).setup();
        try {
            for (int id : new int[] {R.id.toggle, R.id.keep_alive_toggle}) {
                CompoundButton toggle = main.get().findViewById(id);
                boolean before = toggle.isChecked();
                tap(toggle, true);
                assertEquals("obscured tap on " + id, before, toggle.isChecked());
            }
        } finally {
            main.pause().stop().destroy();
        }
        ActivityController<SettingsActivity> settings =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        try {
            CompoundButton toggle = settings.get().findViewById(R.id.settings_automation_toggle);
            tap(toggle, true);
            assertFalse(toggle.isChecked());
            assertFalse(KeepADBAutomation.isEnabled(context));
        } finally {
            settings.pause().stop().destroy();
        }
    }

    @Test
    public void thePluginSaveButtonIsGuardedInCodeNotByTheSilentAttribute() {
        ActivityController<KeepADBPluginEditActivity> plugin =
                Robolectric.buildActivity(KeepADBPluginEditActivity.class).setup();
        try {
            View save = plugin.get().findViewById(R.id.plugin_save);
            assertFalse(save.getFilterTouchesWhenObscured());
            save.setEnabled(true); // a guard only sees touches on an enabled view
            ShadowToast.reset();
            tap(save, true);
            assertTrue(ShadowToast.showedToast(context.getString(R.string.touch_obscured_ignored)));
        } finally {
            plugin.pause().stop().destroy();
        }
    }

    private static void tap(View view, boolean obscured) {
        long now = SystemClock.uptimeMillis();
        view.dispatchTouchEvent(event(now, MotionEvent.ACTION_DOWN, obscured));
        view.dispatchTouchEvent(event(now, MotionEvent.ACTION_UP, obscured));
    }

    private static MotionEvent event(long time, int action, boolean obscured) {
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties()};
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords()};
        coords[0].x = 5;
        coords[0].y = 5;
        return MotionEvent.obtain(time, time, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, 0,
                obscured ? MotionEvent.FLAG_WINDOW_IS_OBSCURED : 0);
    }
}
