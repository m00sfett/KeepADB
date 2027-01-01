package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import android.app.Activity;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h600dp")
public class AdaptiveHomeTest {
    @Test public void wideResourceStacksWhenTextMakesEffectiveWidthSmall() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(R.layout.activity_main);
        AdaptiveHome.configure(activity, false);
        LinearLayout panel = activity.findViewById(R.id.main_task_areas_panel);
        assertEquals(LinearLayout.VERTICAL, panel.getOrientation());
        assertEquals(LinearLayout.LayoutParams.MATCH_PARENT,
                panel.findViewById(R.id.panel_adb_column).getLayoutParams().width);
    }
}
