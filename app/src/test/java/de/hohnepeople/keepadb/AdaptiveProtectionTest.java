package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1000dp-h800dp")
public class AdaptiveProtectionTest {
    @Rule public final KeepADBNetworkResetRule reset = new KeepADBNetworkResetRule();

    @Test public void wideProtectionOffersOtherTopicsAndBackReturnsToProtection() {
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class).setup().get();
        View overview = protection.findViewById(R.id.settings_overview);
        assertNotNull(overview);
        View appearance = overview.findViewWithTag("topic:appearance");
        assertNotNull(appearance);
        appearance.performClick();
        Intent next = shadowOf(protection).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), next.getComponent().getClassName());
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class, next).setup().get();
        assertEquals("appearance", settings.currentTopic());
        settings.onBackPressed();
        assertTrue(settings.isFinishing());
        assertFalse(protection.isFinishing());
    }

    @Test public void wideProtectionKeepsSearchAfterRotation() {
        org.robolectric.android.controller.ActivityController<ProtectionActivity> controller =
                Robolectric.buildActivity(ProtectionActivity.class).setup();
        EditText search = controller.get().findViewById(R.id.settings_search_field);
        assertNotNull(search);
        search.setText("timer");
        controller.recreate();
        assertEquals("timer", ((EditText) controller.get().findViewById(R.id.settings_search_field))
                .getText().toString());
    }
    @Test public void searchIsCarriedFromSettingsToProtection() {
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        ((EditText) settings.findViewById(R.id.settings_search_field)).setText("network");
        settings.openTopic("protection");
        Intent intent = shadowOf(settings).getNextStartedActivity();
        ProtectionActivity protection = Robolectric.buildActivity(ProtectionActivity.class, intent).setup().get();
        assertEquals("network", ((EditText) protection.findViewById(R.id.settings_search_field)).getText().toString());
    }

    @Test public void compactRoundTripRestoresWideSearch() {
        org.robolectric.android.controller.ActivityController<ProtectionActivity> first =
                Robolectric.buildActivity(ProtectionActivity.class).setup();
        ((EditText) first.get().findViewById(R.id.settings_search_field)).setText("timer");
        android.os.Bundle wide = new android.os.Bundle();
        first.pause().saveInstanceState(wide).stop().destroy();
        org.robolectric.RuntimeEnvironment.setQualifiers("w360dp-h800dp");
        org.robolectric.android.controller.ActivityController<ProtectionActivity> compact =
                Robolectric.buildActivity(ProtectionActivity.class).setup(wide);
        assertNull(compact.get().findViewById(R.id.settings_search_field));
        android.os.Bundle narrow = new android.os.Bundle();
        compact.pause().saveInstanceState(narrow).stop().destroy();
        org.robolectric.RuntimeEnvironment.setQualifiers("w1000dp-h800dp");
        ProtectionActivity restored = Robolectric.buildActivity(ProtectionActivity.class).setup(narrow).get();
        assertEquals("timer", ((EditText) restored.findViewById(R.id.settings_search_field)).getText().toString());
    }
}
