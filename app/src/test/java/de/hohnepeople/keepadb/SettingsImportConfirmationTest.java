package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * #1224: the Settings import confirmation as the user sees it: the weaker-file warning, the switch
 * list and its order, the webhook destination without secrets, the API 30 list, and that only
 * "Import" writes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsImportConfirmationTest {
    private static final Uri FILE = Uri.parse("content://de.hohnepeople.keepadb.test/import.json");
    private static final String SECRET_URL =
            "https://user:s3cretPw@hooks.example.test/push/TOKEN123456?key=QUERYSECRET";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Context context;
    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        resetPrefs();
        KeepADB.resetForTesting();
    }

    @After
    public void tearDown() {
        if (controller != null) controller.pause().stop().destroy();
        resetPrefs();
        KeepADB.resetForTesting();
    }

    @Test
    public void aWeakerFileWarnsFirstAndListsTheSwitchesInTheirOrder() throws Exception {
        String file = fileWithAllSwitchesOff();
        String message = message(importFile(file));

        assertTrue(message, message.startsWith(context.getString(R.string.settings_backup_import_weaker)));
        String off = context.getString(R.string.settings_backup_import_switches_off,
                context.getString(R.string.untrusted_shutdown_title) + ", "
                        + context.getString(R.string.open_network_shutdown_title) + ", "
                        + context.getString(R.string.security_check_title));
        assertTrue(message, message.contains(off));
    }

    @Test
    public void anUnchangedFileHasNoWarning() throws Exception {
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        String message = message(importFile(file));

        assertFalse(message, message.contains(context.getString(R.string.settings_backup_import_weaker)));
        assertFalse(message, message.contains(context.getString(R.string.settings_backup_import_switches_off, "")
                .trim()));
    }

    @Test
    @Config(sdk = 30)
    public void android11OmitsTheSecurityCheckFromTheSwitchList() throws Exception {
        String message = message(importFile(fileWithAllSwitchesOff()));

        String off = context.getString(R.string.settings_backup_import_switches_off,
                context.getString(R.string.untrusted_shutdown_title) + ", "
                        + context.getString(R.string.open_network_shutdown_title));
        assertTrue(message, message.contains(off + "\n") || message.endsWith(off));
        assertFalse(message, message.contains(context.getString(R.string.security_check_title)));
    }

    @Test
    public void theWebhookDestinationShowsTheHostButNoSecret() throws Exception {
        KeepADBPreferences.setRegisterWebhookUrl(context, SECRET_URL);
        String file = KeepADBSettingsBackup.export(context, true, 1_000L, "test");
        resetPrefs();
        String message = message(importFile(file));

        assertTrue(message, message.contains("hooks.example.test"));
        for (String secret : new String[] {"s3cretPw", "TOKEN123456", "QUERYSECRET", "user:"}) {
            assertFalse(secret + " in: " + message, message.contains(secret));
        }
    }

    @Test
    public void cancellingWritesNothing() throws Exception {
        AlertDialog dialog = importFile(fileWithAllSwitchesOff());
        Map<String, Object> before = managed();

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(dialog.isShowing());
        assertEquals(before, managed());
    }

    @Test
    public void confirmingAppliesTheFile() throws Exception {
        String file = fileWithAllSwitchesOff();
        AlertDialog dialog = importFile(file);

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        for (String key : KeepADBSettingsBackup.PROTECTION_SWITCHES) {
            assertEquals(key, Boolean.FALSE, prefs().getAll().get(key));
        }
    }

    /** The confirmation belongs to its page; a link that left it ends the import unconfirmed. */
    @Test
    public void aFileStillBeingReadAsksNothingOnAnotherPage() throws Exception {
        String file = fileWithAllSwitchesOff();
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        controller.get().openTopic("diagnostics");
        shadowOf(Looper.getMainLooper()).idle();
        shadowOf(context.getContentResolver()).registerInputStream(FILE,
                new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)));
        controller.get().onActivityResult(KeepADBSettingsBackupController.REQUEST_IMPORT,
                Activity.RESULT_OK, new Intent().setData(FILE));
        controller.newIntent(SettingsActivity.entryIntent(context, "timer"));
        long deadline = System.currentTimeMillis() + 5_000;
        while (KeepADBSettingsBackupController.inFlight != null
                && System.currentTimeMillis() < deadline) Thread.sleep(10);
        Thread.sleep(50); // the reader posts its result right after it is done
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("timer", controller.get().currentTopic());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue("No dialog of the page before", dialog == null || !dialog.isShowing());
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    /** A file in which all three shutdown/check switches are off; the device is reset after. */
    private String fileWithAllSwitchesOff() throws Exception {
        SharedPreferences.Editor editor = prefs().edit();
        for (String key : KeepADBSettingsBackup.PROTECTION_SWITCHES) editor.putBoolean(key, false);
        editor.commit();
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        resetPrefs();
        return file;
    }

    private AlertDialog importFile(String content) {
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        shadowOf(context.getContentResolver()).registerInputStream(FILE,
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
        controller.get().onActivityResult(KeepADBSettingsBackupController.REQUEST_IMPORT,
                Activity.RESULT_OK, new Intent().setData(FILE));
        long deadline = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            if (dialog != null && dialog.isShowing()) return dialog;
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AssertionError("no confirmation after the file was picked");
    }

    private static String message(AlertDialog dialog) {
        return String.valueOf(shadowOf(dialog).getMessage());
    }

    private Map<String, Object> managed() {
        Map<String, Object> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (KeepADBSettingsBackup.ruleFor(e.getKey()) != null) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /** A device as after setup: every protection switch on. */
    private void resetPrefs() {
        prefs().edit().clear().commit();
        KeepADBPreferencesMigrations.migratePrivacySplit(context);
        SharedPreferences.Editor editor = prefs().edit();
        for (String key : KeepADBSettingsBackup.PROTECTION_SWITCHES) editor.putBoolean(key, true);
        editor.commit();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
}
