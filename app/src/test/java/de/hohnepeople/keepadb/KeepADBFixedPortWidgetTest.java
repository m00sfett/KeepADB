package de.hohnepeople.keepadb;

import static de.hohnepeople.keepadb.KeepADBWidgetTestSupport.applyAndMeasure;
import static de.hohnepeople.keepadb.KeepADBWidgetTestSupport.description;
import static de.hohnepeople.keepadb.KeepADBWidgetTestSupport.hero;
import static de.hohnepeople.keepadb.KeepADBWidgetTestSupport.port;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.KeepADBWidgetLayout.SizeClass;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #1069 (Sol review of PR #1088, finding 2): every port-bearing widget size, the overview shapes
 * and the Quick Settings tile mark the fixed port. Narrow places show the short marker, TalkBack
 * always hears the full "TCP (unencrypted)". Without the fixed port nothing changes. The views are
 * the real RemoteViews applied and laid out.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortWidgetTest {

    @Rule
    public final KeepADBNetworkResetRule networkResetRule = new KeepADBNetworkResetRule();
    @Rule
    public final KeepADBRegisterClientResetRule registerResetRule = new KeepADBRegisterClientResetRule();

    private static final String HOST = "10.20.30.40";
    private static final int TLS_PORT = 41873;
    private static final String FULL = "TCP (unencrypted)";
    private static final int WIDGET_ID = 7;

    private final AtomicBoolean wifi = new AtomicBoolean(true);
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBWidgetConfig.clearAll(context);
        KeepADBPreferencesMigrations.migratePrivacySplit(context);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting(context);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(wifi::get);
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport());
        KeepADBEndpointCoordinator.seedEndpointForTesting(HOST, TLS_PORT, 1L);
    }

    @After
    public void tearDown() {
        KeepADBRegisterClientResetRule.awaitIdle();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBWidgetConfig.clearAll(context);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    private void activate() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 5555).commit();
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
    }

    private static int[] room(SizeClass sizeClass) {
        switch (sizeClass) {
            case ONE: return new int[] {68, 89};
            case HERO: return new int[] {140, 72};
            case ROW1: return new int[] {144, 89};
            case ROW2: return new int[] {220, 89};
            case STACK: return new int[] {114, 150};
            case STRIP_LOW: return new int[] {296, 72};
            case STRIP: return new int[] {296, 89};
            case GRID: return new int[] {144, 193};
            case PANEL:
            default: return new int[] {296, 193};
        }
    }

    private View render(SizeClass sizeClass) {
        KeepADBWidgetState projection = KeepADBWidgetState.project(context, false);
        int[] room = room(sizeClass);
        return applyAndMeasure(context, KeepADBWidgetViews.forSize(context, WIDGET_ID,
                KeepADBWidgetConfig.defaults(), projection, sizeClass), room[0], room[1]);
    }

    @Test
    public void controlWidget_everySize_marksTheFixedPortAndSpeaksTheFullLabel() {
        activate();
        for (SizeClass sizeClass : SizeClass.values()) {
            View control = hero(render(sizeClass));
            String shown = port(control);
            if (shown != null) {
                assertEquals(sizeClass + " visible port", "Port 5555 · TCP", shown);
            }
            assertTrue(sizeClass + " description: " + description(control),
                    description(control).contains(FULL));
        }
    }

    @Test
    public void controlWidget_withoutTheFixedPort_isUnchanged() {
        for (SizeClass sizeClass : SizeClass.values()) {
            View control = hero(render(sizeClass));
            String shown = port(control);
            if (shown != null) assertEquals(sizeClass.name(), "Port " + TLS_PORT, shown);
            assertFalse(sizeClass.name(), description(control).contains("TCP"));
        }
    }

    @Test
    public void overview_wideAndCompactShapes_markTheFixedPort() {
        activate();
        KeepADBOverviewContent.Row row = KeepADBOverviewContent.of(context,
                KeepADBWidgetState.project(context, false)).adb;
        assertEquals("Port 5555 @ 10.20.30.40 · " + FULL, row.value);
        assertEquals("Port 5555 · TCP", row.shortValue);
        for (KeepADBOverviewViews.Shape shape : KeepADBOverviewViews.Shape.values()) {
            View view = applyAndMeasure(context, KeepADBOverviewViews.forShape(context,
                    KeepADBWidgetState.project(context, false), shape),
                    shape == KeepADBOverviewViews.Shape.WIDE ? 296 : 144, 176);
            String text = KeepADBOverviewWidgetTest.visibleText(view);
            assertTrue(shape + ": " + text, text.contains("5555") && text.contains("TCP"));
        }
    }

    @Test
    public void overview_withoutTheFixedPort_isUnchanged() {
        KeepADBOverviewContent.Row row = KeepADBOverviewContent.of(context,
                KeepADBWidgetState.project(context, false)).adb;
        assertEquals("Port " + TLS_PORT + " @ 10.20.30.40", row.value);
        assertEquals("Port " + TLS_PORT, row.shortValue);
    }

    @Test
    public void quickSettingsTile_shortMarkerVisible_fullLabelSpoken() {
        assertEquals("Port " + TLS_PORT, KeepADBTileService.connectedSubtitle(context,
                KeepADBWidgetState.project(context)));
        assertNull(KeepADBTileService.connectedDescription(context,
                KeepADBWidgetState.project(context)));
        activate();
        KeepADBWidgetState projection = KeepADBWidgetState.project(context);
        assertEquals("Port 5555 · TCP", KeepADBTileService.connectedSubtitle(context, projection));
        assertTrue(KeepADBTileService.connectedDescription(context, projection).contains(FULL));
    }

    @Test
    public void detailsHidden_stillMarksTheMode_withoutThePort() {
        activate();
        KeepADBPreferences.setWidgetPrivacyEnabled(context, true);
        KeepADBWidgetState projection = KeepADBWidgetState.project(context);
        String subtitle = KeepADBTileService.connectedSubtitle(context, projection);
        assertFalse(subtitle, subtitle.contains("5555"));
        assertTrue(subtitle, subtitle.endsWith("· TCP"));
    }
}
