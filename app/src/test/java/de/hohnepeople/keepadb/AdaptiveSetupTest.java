package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import android.app.Activity;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1000dp-h800dp")
public class AdaptiveSetupTest {
    @Test public void wideStartPlacesActionsAndGoalsInColumns() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout content = new LinearLayout(activity);
        SetupPages pages = new SetupPages(activity, new SetupPages.Host() {
            public void choose(SetupGoal goal) {}
            public void open(SetupPage page) {}
            public void answered() {}
            public void redraw() {}
            public void showConnectHelp() {}
        });
        pages.addStart(content, () -> {});
        LinearLayout columns = (LinearLayout) content.getChildAt(0);
        assertEquals(LinearLayout.HORIZONTAL, columns.getOrientation());
        assertEquals(2, columns.getChildCount());
        assertNotNull(columns.findViewWithTag(SetupGoal.ONLY));
        assertNotNull(columns.findViewWithTag(SetupGoal.AUTOMATE));
    }
}
