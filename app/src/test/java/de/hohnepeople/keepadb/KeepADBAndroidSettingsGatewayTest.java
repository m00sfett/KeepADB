package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBAndroidSettingsGatewayTest {
    private static final String SYSTEM_KEY = "adb_wifi_enabled";
    private final Context context = ApplicationProvider.getApplicationContext();
    private final ContentResolver resolver = context.getContentResolver();
    private final KeepADBAndroidSettingsGateway gateway = new KeepADBAndroidSettingsGateway();

    @Test
    public void observersWatchTheWirelessDebuggingSetting() {
        assertEquals(Settings.Global.getUriFor(SYSTEM_KEY), KeepADBAndroidSettingsGateway.wifiAdbUri());
    }

    @Test
    public void onlyOneMeansEnabled() {
        assertNull(Settings.Global.getString(resolver, SYSTEM_KEY));
        assertFalse(gateway.isEnabled(context));
        for (int value : new int[] {1, 0, 2, -1}) {
            Settings.Global.putInt(resolver, SYSTEM_KEY, value);
            assertEquals("value " + value, value == 1, gateway.isEnabled(context));
        }
    }

    @Test
    public void writesOneAndZeroToTheObservedSetting() {
        assertTrue(gateway.write(context, true));
        assertEquals(1, Settings.Global.getInt(resolver, SYSTEM_KEY, -1));
        assertTrue(gateway.write(context, false));
        assertEquals(0, Settings.Global.getInt(resolver, SYSTEM_KEY, -1));
    }
}
