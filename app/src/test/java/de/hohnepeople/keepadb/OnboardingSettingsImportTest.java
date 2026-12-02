package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * #1093: the intro of the full setup assistant offers the Settings backup's import. The path is
 * the one of Settings → Settings backup; these tests pin the handoff and that the steps after an
 * import start from the imported values and write nothing the user did not choose.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OnboardingSettingsImportTest {
    private static final Uri FILE = Uri.parse("content://de.hohnepeople.keepadb.test/settings.json");

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Context context;
    private final List<ActivityController<?>> controllers = new ArrayList<>();

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        resetPrefs();
        KeepADB.resetForTesting();
        KeepADBOnboarding.setAutoStartEnabledForTesting(true);
    }

    @After
    public void tearDown() {
        for (int i = controllers.size() - 1; i >= 0; i--) {
            try {
                controllers.get(i).pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // Already finished.
            }
        }
        resetPrefs();
        KeepADB.resetForTesting();
        KeepADBForceMode.resetForTesting();
    }

    @Test
    public void theIntroOffersTheImportAndItOpensTheDocumentPicker() {
        OnboardingActivity assistant = start(OnboardingActivity.autoStartIntent(context));
        View button = assistant.findViewById(R.id.onboarding_import_settings);
        assertNotNull("the intro offers the import", button);
        assertEquals(View.VISIBLE, button.getVisibility());
        assertEquals(context.getString(R.string.onboarding_import_hint),
                ((android.widget.TextView) assistant.findViewById(R.id.onboarding_import_hint))
                        .getText().toString());

        button.performClick();
        org.robolectric.shadows.ShadowActivity.IntentForResult picker =
                shadowOf(assistant).getNextStartedActivityForResult();
        assertEquals(KeepADBSettingsBackupController.REQUEST_IMPORT, picker.requestCode);
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.getAction());
        assertTrue(picker.intent.hasCategory(Intent.CATEGORY_OPENABLE));
        assertFalse("nothing is decided by opening the picker", assistant.isFinishing());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));
    }

    @Test
    public void onlyTheIntroOffersIt() {
        OnboardingActivity assistant = start(OnboardingActivity.autoStartIntent(context));
        click(assistant, R.id.onboarding_next);
        assertNull(assistant.findViewById(R.id.onboarding_import_settings));

        OnboardingActivity single = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        assertNull("a single step has no intro", single.findViewById(R.id.onboarding_import_settings));
    }

    @Test
    public void aConfirmedFileBecomesTheBaselineAndTheStepsKeepIt() throws Exception {
        String file = exportedFile();
        resetPrefs(); // the reinstall
        OnboardingActivity assistant = start(OnboardingActivity.autoStartIntent(context));
        android.provider.Settings.Global.putInt(context.getContentResolver(), "adb_wifi_enabled", 0);
        int permissionBefore = context.checkSelfPermission(
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        pickFile(assistant, file);

        AlertDialog confirm = awaitDialog();
        assertEquals(context.getString(R.string.settings_backup_import_title),
                title(confirm));
        assertEquals("nothing changes before the confirmation",
                KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle(); // the dialog delivers its click as a message

        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.BALANCED,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        assertTrue(KeepADBPreferences.isNotificationPrivacyEnabled(context));
        assertTrue(KeepADBNetworkBlocklist.isSsidBlocked(context, "Airport"));
        assertFalse("an import never turns Keep-Alive on",
                KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals("an import never turns Wifi-ADB on", 0, android.provider.Settings.Global.getInt(
                context.getContentResolver(), "adb_wifi_enabled", -1));
        assertEquals("an import grants no system permission", permissionBefore,
                context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS));
        assertFalse("an import never starts reporting",
                KeepADBPreferences.isRegisterWebhookEnabled(context));
        assertEquals("the assistant is still open and not marked closed", 0,
                KeepADBPreferences.getOnboardingCompletedVersion(context));
        assertFalse(assistant.isFinishing());
        assertNotNull("the intro is shown again", assistant.findViewById(R.id.onboarding_import_settings));

        Map<String, Object> imported = managed();
        click(assistant, R.id.onboarding_next); // Keep-Alive
        click(assistant, R.id.onboarding_next); // Protection
        assertTrue("the step starts from the imported level", cards(assistant).get(1).isActivated());
        for (int i = 0; i < OnboardingActivity.buildSteps().size() - 1; i++) {
            click(assistant, R.id.onboarding_next);
        }
        click(assistant, R.id.onboarding_next); // summary
        click(assistant, R.id.onboarding_next); // Done
        assertTrue(assistant.isFinishing());

        assertEquals("walking through without a change keeps every imported value",
                imported, managed());
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(KeepADBOnboarding.CURRENT_VERSION,
                KeepADBPreferences.getOnboardingCompletedVersion(context));
    }

    @Test
    public void anInvalidFileChangesNothingAndDoesNotCompleteTheAssistant() {
        OnboardingActivity assistant = start(OnboardingActivity.autoStartIntent(context));
        Map<String, Object> before = managed();
        pickFile(assistant, "{\"format\":\"something-else\"}");

        AlertDialog error = awaitDialog();
        assertEquals(context.getString(R.string.settings_backup_error_title), title(error));
        assertEquals(before, managed());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));
        assertFalse(assistant.isFinishing());
    }

    @Test
    public void cancelingTheConfirmationOrThePickerChangesNothing() throws Exception {
        String file = exportedFile();
        resetPrefs();
        OnboardingActivity assistant = start(OnboardingActivity.autoStartIntent(context));
        Map<String, Object> before = managed();

        assistant.onActivityResult(KeepADBSettingsBackupController.REQUEST_IMPORT,
                Activity.RESULT_CANCELED, null);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull("a canceled picker opens no dialog", ShadowAlertDialog.getLatestAlertDialog());

        pickFile(assistant, file);
        awaitDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(before, managed());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));
        assertFalse(assistant.isFinishing());
    }

    @Test
    public void aClosedScreenGetsNoCallbackFromAStalledRead() throws Exception {
        String file = exportedFile();
        resetPrefs();
        BlockingStream stream = new BlockingStream(file);
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.autoStartIntent(context)).setup();
        controllers.add(controller);
        try {
            pickStream(controller.get(), stream);
            stream.awaitEntered(1);
            controller.pause().stop().destroy();
            stream.release();
            Thread.sleep(200); // the worker finishes and finds nobody to tell
            shadowOf(Looper.getMainLooper()).idle();
            assertNull("no dialog for a destroyed screen", ShadowAlertDialog.getLatestAlertDialog());
        } finally {
            stream.release();
        }
    }

    @Test
    public void aSupersededStalledReadDoesNotKeepTheScreenAlive() throws Exception {
        String file = exportedFile();
        resetPrefs();
        Uri other = Uri.parse("content://de.hohnepeople.keepadb.test/other.json");
        BlockingStream first = new BlockingStream(file);
        BlockingStream second = new BlockingStream(file);
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.autoStartIntent(context)).setup();
        controllers.add(controller);
        try {
            pickStream(controller.get(), FILE, first);
            first.awaitEntered(1);
            KeepADBSettingsBackupController.Read readA = KeepADBSettingsBackupController.inFlight;
            assertTrue(readA.hasOwner());
            pickStream(controller.get(), other, second); // a different file while A stalls
            second.awaitEntered(1);
            KeepADBSettingsBackupController.Read readB = KeepADBSettingsBackupController.inFlight;
            assertFalse("the superseded read lets go of the screen at once", readA.hasOwner());
            assertTrue(readB.hasOwner());

            controller.pause().stop().destroy();
            assertFalse("a destroyed screen owns no read", readB.hasOwner());
            first.release();
            second.release();
            Thread.sleep(200);
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(ShadowAlertDialog.getLatestAlertDialog());
        } finally {
            first.release();
            second.release();
        }
    }

    /** #1095 review: a read owned by another screen is detached too when it is superseded. */
    @Test
    public void aSupersededReadOfAnotherScreenLetsGoOfThatScreen() throws Exception {
        String file = exportedFile();
        resetPrefs();
        Uri other = Uri.parse("content://de.hohnepeople.keepadb.test/other.json");
        BlockingStream first = new BlockingStream(file);
        BlockingStream second = new BlockingStream(file);
        ActivityController<OnboardingActivity> a = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.autoStartIntent(context)).setup();
        ActivityController<OnboardingActivity> b = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.autoStartIntent(context)).setup();
        controllers.add(a);
        controllers.add(b);
        try {
            pickStream(a.get(), FILE, first);
            first.awaitEntered(1);
            KeepADBSettingsBackupController.Read readA = KeepADBSettingsBackupController.inFlight;
            assertTrue(readA.hasOwner());
            pickStream(b.get(), other, second); // another screen picks while A's read stalls
            second.awaitEntered(1);
            assertFalse("the other screen's superseded read lets go of it", readA.hasOwner());
        } finally {
            first.release();
            second.release();
        }
    }

    @Test
    public void aRecreatedScreenWaitsForTheStalledReadInsteadOfStartingAnother() throws Exception {
        String file = exportedFile();
        resetPrefs();
        BlockingStream stream = new BlockingStream(file);
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.autoStartIntent(context)).setup();
        controllers.add(controller);
        try {
            OnboardingActivity first = controller.get();
            pickStream(first, stream);
            stream.awaitEntered(1);
            controller.recreate(); // rotation: the pending file is handed to the new screen
            OnboardingActivity second = controller.get();
            assertTrue(first != second);
            Thread.sleep(200);
            assertEquals("the restored screen starts no second read", 1, stream.entered());

            stream.release();
            AlertDialog confirm = awaitDialog();
            assertTrue("the answer goes to the new screen", hostOf(confirm) == second);
        } finally {
            stream.release();
        }
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    /** A file of a device that is not on the new-installation defaults. */
    private String exportedFile() throws Exception {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setTrustByNameEnabled(context, true);
        KeepADBNetworkBlocklist.blockSsid(context, "Airport");
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        return KeepADBSettingsBackup.export(context, false, 1_000L, "test");
    }

    private void pickFile(OnboardingActivity assistant, String content) {
        pickStream(assistant, new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private void pickStream(OnboardingActivity assistant, java.io.InputStream stream) {
        pickStream(assistant, FILE, stream);
    }

    private void pickStream(OnboardingActivity assistant, Uri uri, java.io.InputStream stream) {
        shadowOf(context.getContentResolver()).registerInputStream(uri, stream);
        assistant.onActivityResult(KeepADBSettingsBackupController.REQUEST_IMPORT,
                Activity.RESULT_OK, new Intent().setData(uri));
    }

    /** A provider that stalls: reads block until {@link #release}; counts how many reads arrived. */
    private static final class BlockingStream extends ByteArrayInputStream {
        private final java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        private final java.util.concurrent.atomic.AtomicInteger entered =
                new java.util.concurrent.atomic.AtomicInteger();

        BlockingStream(String content) {
            super(content.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public synchronized int read(byte[] b, int off, int len) {
            entered.incrementAndGet();
            try {
                gate.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return super.read(b, off, len);
        }

        int entered() {
            return entered.get();
        }

        void release() {
            gate.countDown();
        }

        void awaitEntered(int count) throws InterruptedException {
            for (int i = 0; i < 500 && entered.get() < count; i++) Thread.sleep(10);
            assertEquals(count, entered.get());
        }
    }

    /** The file is read on a worker thread and shown on the main one: let both run. */
    private AlertDialog awaitDialog() {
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
        throw new AssertionError("no dialog after the file was picked");
    }

    private static Context hostOf(AlertDialog dialog) {
        Context c = dialog.getContext();
        while (c instanceof android.content.ContextWrapper && !(c instanceof Activity)) {
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return c;
    }

    private String title(AlertDialog dialog) {
        return ((android.widget.TextView) dialog.findViewById(
                context.getResources().getIdentifier("alertTitle", "id", "android"))).getText()
                .toString();
    }

    private Map<String, Object> managed() {
        Map<String, Object> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (KeepADBSettingsBackup.ruleFor(e.getKey()) != null) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    private void resetPrefs() {
        prefs().edit().clear().commit();
        KeepADBPreferencesMigrations.migratePrivacySplit(context);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private OnboardingActivity start(Intent intent) {
        ActivityController<OnboardingActivity> controller =
                Robolectric.buildActivity(OnboardingActivity.class, intent).setup();
        controllers.add(controller);
        return controller.get();
    }

    private void click(Activity activity, int id) {
        View view = activity.findViewById(id);
        assertEquals("button " + id + " must be visible", View.VISIBLE, view.getVisibility());
        view.performClick();
    }

    private List<View> cards(Activity activity) {
        List<View> result = new ArrayList<>();
        collect(activity.findViewById(R.id.onboarding_page_content), result);
        return result;
    }

    private void collect(View view, List<View> out) {
        if (view.getId() == R.id.choice_card) out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }
}
