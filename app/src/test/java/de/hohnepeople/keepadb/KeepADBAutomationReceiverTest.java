package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

/** #1226: the exported receiver with valid, malformed and failing extras. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBAutomationReceiverTest {
    private static final String REPLY = "com.example.tasker";

    private Application app;
    private final List<String> calls = new ArrayList<>();
    private String token;
    private boolean wifiOn;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBAutomation.setActionsForTesting(new Recording());
        KeepADBAutomation.resetFloodStateForTesting();
        KeepADBAutomation.enable(app);
        token = KeepADBPreferences.getAutomationToken(app);
    }

    @After
    public void tearDown() {
        KeepADBAutomation.setActionsForTesting(null);
        KeepADBAutomation.resetFloodStateForTesting();
    }

    @Test
    public void aValidRequestIsDispatchedAndAnswered() {
        receive(request(KeepADBAutomation.ACTION_WIFI_ADB_ON).putExtra("token", token));
        assertEquals(List.of("wifi:true"), calls);
        Intent reply = lastReply();
        assertEquals("ok", reply.getStringExtra(KeepADBAutomation.EXTRA_RESULT));
        assertEquals("192.168.1.20", reply.getStringExtra(KeepADBAutomation.EXTRA_IP));
    }

    @Test
    public void aTokenOfTheWrongTypeIsRejectedWithoutTheEndpoint() {
        wifiOn = true; // the endpoint is known; a rejected request still must not learn it
        receive(request(KeepADBAutomation.ACTION_WIFI_ADB_ON).putExtra("token", 42));
        assertTrue("nothing switched", calls.isEmpty());
        Intent reply = lastReply();
        assertEquals("rejected_token", reply.getStringExtra(KeepADBAutomation.EXTRA_RESULT));
        assertFalse(reply.hasExtra(KeepADBAutomation.EXTRA_IP));
        assertFalse(reply.hasExtra(KeepADBAutomation.EXTRA_PORT));
    }

    @Test
    public void extrasThatFailToReadAreDroppedWithoutACrash() {
        int before = shadowOf(app).getBroadcastIntents().size();
        Intent broken = new Intent(KeepADBAutomation.ACTION_WIFI_ADB_ON) {
            @Override
            public String getStringExtra(String name) {
                // A foreign extra fails on the first read, as the whole bundle unparcels at once.
                throw new RuntimeException("BadParcelableException " + token);
            }
        };
        receive(broken);
        assertTrue("nothing switched", calls.isEmpty());
        assertEquals("no reply", before, shadowOf(app).getBroadcastIntents().size());
        for (ShadowLog.LogItem item : ShadowLog.getLogsForTag("KeepADBAutomation")) {
            assertFalse("the log must not echo the extras", item.msg.contains(token));
        }
    }

    @Test
    public void anInvalidReplyPackageGetsNoReply() {
        int before = shadowOf(app).getBroadcastIntents().size();
        receive(new Intent(KeepADBAutomation.ACTION_WIFI_ADB_ON).putExtra("token", token)
                .putExtra(KeepADBAutomation.EXTRA_REPLY_PACKAGE, "not a package!"));
        assertEquals("the valid request still runs", List.of("wifi:true"), calls);
        assertEquals("no reply", before, shadowOf(app).getBroadcastIntents().size());
    }

    private static Intent request(String action) {
        return new Intent(action).putExtra(KeepADBAutomation.EXTRA_REPLY_PACKAGE, REPLY);
    }

    private void receive(Intent intent) {
        new KeepADBAutomationReceiver().onReceive(app, intent);
    }

    private Intent lastReply() {
        List<Intent> sent = shadowOf(app).getBroadcastIntents();
        Intent reply = sent.get(sent.size() - 1);
        assertEquals(KeepADBAutomation.ACTION_RESULT, reply.getAction());
        assertEquals(REPLY, reply.getPackage());
        return reply;
    }

    private final class Recording implements KeepADBAutomation.Actions {
        @Override
        public boolean networkAllowsEnable(Context context) {
            return true;
        }

        @Override
        public KeepADB.ToggleResult setWifiAdb(Context context, boolean on,
                                               KeepADB.EnableGuard guard) {
            calls.add("wifi:" + on);
            wifiOn = on;
            return KeepADB.ToggleResult.APPLIED;
        }

        @Override
        public boolean isWifiAdbOn(Context context) {
            return wifiOn;
        }

        @Override
        public boolean isEnablePending() {
            return false;
        }

        @Override
        public void setKeepAlive(Context context, boolean on) {
            calls.add("keepalive:" + on);
        }

        @Override
        public KeepADBEndpointCoordinator.Snapshot endpoint() {
            return new KeepADBEndpointCoordinator.Snapshot("192.168.1.20", 37000, 1L);
        }

        @Override
        public void refreshSurfaces(Context context) {
        }
    }
}
