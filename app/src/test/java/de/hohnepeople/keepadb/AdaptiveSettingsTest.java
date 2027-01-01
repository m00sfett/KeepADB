package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.os.Bundle;
import android.widget.EditText;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1000dp-h800dp")
public class AdaptiveSettingsTest {
    @Test public void wideSettingsKeepTopicsVisibleNextToDetail() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        activity.openTopic("appearance");
        assertEquals(View.VISIBLE, activity.findViewById(R.id.settings_overview).getVisibility());
        View overview = activity.findViewById(R.id.settings_overview);
        View pages = activity.findViewById(R.id.settings_pages);
        assertTrue(overview.getParent() == pages.getParent());
        assertEquals(android.widget.LinearLayout.HORIZONTAL,
                ((android.widget.LinearLayout) overview.getParent()).getOrientation());
    }
    @Test public void resizeToCompactKeepsPageDraftAndFocus() {
        ActivityController<SettingsActivity> first = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = first.get();
        activity.openTopic("webhook");
        EditText url = activity.findViewById(R.id.settings_webhook_url);
        url.setText("https://draft.example/path");
        url.requestFocus();
        ShadowLooper.idleMainLooper();
        Bundle saved = new Bundle();
        first.pause().saveInstanceState(saved).stop().destroy();
        RuntimeEnvironment.setQualifiers("w360dp-h800dp");
        SettingsActivity restored = Robolectric.buildActivity(SettingsActivity.class).setup(saved).get();
        ShadowLooper.idleMainLooper();
        EditText field = restored.findViewById(R.id.settings_webhook_url);
        assertEquals("webhook", restored.currentTopic());
        assertEquals("https://draft.example/path", field.getText().toString());
        assertTrue(field.isFocused());
        assertEquals(View.GONE, restored.findViewById(R.id.settings_overview).getVisibility());
    }
}
