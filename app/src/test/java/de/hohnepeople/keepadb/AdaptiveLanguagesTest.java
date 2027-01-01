package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, fontScale = 2f)
public class AdaptiveLanguagesTest {
    private void check(String language) {
        Activity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertEquals(language, activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertEquals(View.TEXT_DIRECTION_LTR, activity.findViewById(R.id.settings_webhook_url).getTextDirection());
        assertEquals(View.TEXT_DIRECTION_LTR, activity.findViewById(R.id.settings_fixed_port_port).getTextDirection());
        assertNotNull(activity.getString(R.string.purpose_intro));
    }

    @Test @Config(qualifiers = "de-w360dp-h800dp") public void german() { check("de"); }
    @Test @Config(qualifiers = "ar-w360dp-h800dp") public void arabic() { check("ar"); }
    @Test @Config(qualifiers = "zh-rTW-w360dp-h800dp") public void chinese() { check("zh"); }
}
