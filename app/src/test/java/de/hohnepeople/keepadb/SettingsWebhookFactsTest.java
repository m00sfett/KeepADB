package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #981/#1443: the webhook facts are on the webhook page of Settings, and only while reports are
 * sent. Otherwise its status line says why there are none.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsWebhookFactsTest {
    private static final String URL = "http://100.111.111.21:50829/register/s20";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    @Rule
    public final KeepADBRegisterClientResetRule registerClientResetRule =
            new KeepADBRegisterClientResetRule();

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
    }

    @After
    public void tearDown() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    private SettingsActivity launch() {
        return Robolectric.buildActivity(SettingsActivity.class,
                SettingsActivity.entryIntent(context, "webhook")).setup().get();
    }

    @Test
    public void unconfiguredShowsTheStatusLineAndNoFacts() {
        assertNoFacts(launch());
    }

    @Test
    public void savedButInvalidUrlIsTreatedAsUnconfigured() {
        KeepADBPreferences.setRegisterWebhookUrl(context, "not-a-url");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        assertNoFacts(launch());
    }

    @Test
    public void savedButOffShowsNoFacts() {
        KeepADBPreferences.setRegisterWebhookUrl(context, URL);
        KeepADBPreferences.setRegisterWebhookEnabled(context, false);
        assertNoFacts(launch());
    }

    @Test
    public void setUpAndOnShowsTheFacts() {
        KeepADBPreferences.setRegisterWebhookUrl(context, URL);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        SettingsActivity activity = launch();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.webhook_status_panel).getVisibility());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.webhook_status_details).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.webhook_status_action).getVisibility());
    }

    private void assertNoFacts(SettingsActivity activity) {
        assertEquals(View.GONE, activity.findViewById(R.id.webhook_status_panel).getVisibility());
        String line = ((TextView) activity.findViewById(R.id.settings_webhook_status)).getText().toString();
        assertEquals(KeepADBWebhookStatusText.headerStatus(context), line);
        assertFalse(line.isEmpty());
    }
}
