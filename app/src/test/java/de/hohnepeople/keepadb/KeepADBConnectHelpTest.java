package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;

/**
 * #952: the "Connect a computer" help: three steps, reachable from the link below the endpoint and
 * from the last page of the setup assistant, one button to Android's developer options. It never
 * claims a pairing state and shows no pairing code.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBConnectHelpTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private final List<ActivityController<?>> controllers = new ArrayList<>();

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADBOnboarding.markCompleted(context);
        KeepADB.resetForTesting(context);
        KeepADBPreferences.setAppLanguage(context, "en");
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        ShadowToast.reset();
    }

    @After
    public void tearDown() {
        for (ActivityController<?> controller : controllers) {
            try {
                controller.pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // Already finished.
            }
        }
        shadowOf((android.app.Application) context).checkActivities(false);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting(context);
        KeepADBConnectHelp.wifiHostSource = KeepADBEndpoint::getWifiIpAddress;
        KeepADBEndpointCoordinator.resetForTesting();
    }

    // ---- #1066: real values when known and not hidden, and a copy button per command ---------------

    @Test
    public void commandsCarryTheKnownAddressesWhileTheAppDoesNotHideThem() {
        KeepADBConnectHelp.wifiHostSource = c -> "192.168.0.5";
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);

        assertEquals("adb pair 192.168.0.5:<pairing-port>", KeepADBConnectHelp.pairCommand(context));
        assertEquals("adb connect 192.168.0.5:41007", KeepADBConnectHelp.connectCommand(context));
    }

    @Test
    public void hiddenAddressesAndUnknownValuesKeepThePlaceholders() {
        KeepADBConnectHelp.wifiHostSource = c -> "192.168.0.5";
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);
        KeepADBPreferences.setAppPrivacyEnabled(context, true);

        assertEquals(KeepADBConnectHelp.COMMAND_PAIR, KeepADBConnectHelp.pairCommand(context));
        assertEquals(KeepADBConnectHelp.COMMAND_CONNECT, KeepADBConnectHelp.connectCommand(context));

        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        KeepADBConnectHelp.wifiHostSource = c -> null;
        KeepADBEndpointCoordinator.resetForTesting();
        assertEquals(KeepADBConnectHelp.COMMAND_PAIR, KeepADBConnectHelp.pairCommand(context));
        assertEquals(KeepADBConnectHelp.COMMAND_CONNECT, KeepADBConnectHelp.connectCommand(context));
    }

    @Test
    public void eachCopyButtonCopiesExactlyTheCommandItShows() {
        KeepADBConnectHelp.wifiHostSource = c -> "192.168.0.5";
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);
        List<android.widget.ImageButton> buttons = new ArrayList<>();
        collect(KeepADBConnectHelp.buildContent(context), android.widget.ImageButton.class, buttons);
        assertEquals(2, buttons.size());
        android.content.ClipboardManager clipboard =
                context.getSystemService(android.content.ClipboardManager.class);

        buttons.get(0).performClick();
        assertEquals("adb pair 192.168.0.5:<pairing-port>",
                clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        assertEquals(context.getString(R.string.connect_help_copy_pair),
                buttons.get(0).getContentDescription());

        buttons.get(1).performClick();
        assertEquals("adb connect 192.168.0.5:41007",
                clipboard.getPrimaryClip().getItemAt(0).getText().toString());
    }

    @Test
    public void anOpenHelpHidesTheAddressesAgainWhenTheScreenReturnsMasked() {
        // #1066 review: "Show on this screen" ends when the screen leaves the front.
        KeepADBConnectHelp.wifiHostSource = c -> "192.168.0.5";
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        MainActivity activity = controller.get();
        KeepADBPrivacy.setScreenMasked(activity, false);
        activity.findViewById(R.id.connect_help).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(allText(dialog).contains("adb pair 192.168.0.5:<pairing-port>"));

        controller.pause().stop().restart().start().resume();

        String shown = allText(dialog);
        assertFalse("no unmasked address after the return", shown.contains("192.168.0.5"));
        assertTrue(shown.contains(KeepADBConnectHelp.COMMAND_PAIR));
        assertTrue(shown.contains(KeepADBConnectHelp.COMMAND_CONNECT));
    }

    @Test
    public void anOpenHelpFollowsAReplacedOrLostEndpoint() throws Exception {
        // #1066 review round 2: endpoint callbacks while the help stays open.
        KeepADBConnectHelp.wifiHostSource = c -> "192.168.0.5";
        MainActivity activity = openHome();
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);
        activity.findViewById(R.id.connect_help).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(allText(dialog).contains("adb connect 192.168.0.5:41007"));
        java.lang.reflect.Field field =
                KeepADBEndpointCoordinator.class.getDeclaredField("endpointListener");
        field.setAccessible(true);
        KeepADBEndpointCoordinator.EndpointListener listener =
                (KeepADBEndpointCoordinator.EndpointListener) field.get(null);

        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 42222, 2L);
        listener.onEndpoint("192.168.0.5", 42222);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(allText(dialog).contains("adb connect 192.168.0.5:42222"));

        KeepADBEndpointCoordinator.seedEndpointForTesting(null, 0, 0L);
        listener.onUnavailable();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(allText(dialog).contains(KeepADBConnectHelp.COMMAND_CONNECT));
    }

    @Test
    public void theAssistantsOpenHelpFollowsAReplacedOrLostEndpoint() throws Exception {
        // #1081: like the home screen, while the help is open in front.
        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 41007, 1L);
        ActivityController<OnboardingActivity> controller =
                Robolectric.buildActivity(OnboardingActivity.class, OnboardingActivity.fullIntent(context))
                        .setup();
        controllers.add(controller);
        OnboardingActivity assistant = controller.get();
        int pages = OnboardingActivity.buildSteps().size();
        for (int i = 0; i <= pages; i++) assistant.findViewById(R.id.onboarding_next).performClick();
        assistant.findViewById(R.id.onboarding_connect_help).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(allText(dialog).contains("adb connect 192.168.0.5:41007"));
        java.lang.reflect.Field field =
                KeepADBEndpointCoordinator.class.getDeclaredField("endpointListener");
        field.setAccessible(true);
        KeepADBEndpointCoordinator.EndpointListener listener =
                (KeepADBEndpointCoordinator.EndpointListener) field.get(null);
        assertNotNull("the open help listens for endpoint changes", listener);

        KeepADBEndpointCoordinator.seedEndpointForTesting("192.168.0.5", 42222, 2L);
        listener.onEndpoint("192.168.0.5", 42222);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(allText(dialog).contains("adb connect 192.168.0.5:42222"));

        dialog.dismiss();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull("the slot is given back with the dialog", field.get(null));
    }

    private static <T extends View> void collect(View view, Class<T> type, List<T> out) {
        if (type.isInstance(view)) out.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, out);
        }
    }

    // ---- From the home screen ------------------------------------------------------------------------

    @Test
    public void theLinkBelowTheEndpointOpensTheHelpWithThreeStepsAndMonospaceCommands() {
        MainActivity activity = openHome();
        View link = activity.findViewById(R.id.connect_help);
        assertTrue("a button, not another card", link instanceof Button);
        assertTrue(link.getMinimumHeight() >= 48 * context.getResources().getDisplayMetrics().density - 1
                || ((Button) link).getMinHeight() >= 48 * context.getResources().getDisplayMetrics().density - 1);
        assertEquals(context.getString(R.string.connect_help_link), ((Button) link).getText().toString());
        // Below the endpoint row; only the one-time pairing hint (#1119) may stand in between.
        ViewGroup block = (ViewGroup) link.getParent();
        assertEquals(block.indexOfChild(activity.findViewById(R.id.endpoint_row)) + 1,
                block.indexOfChild(activity.findViewById(R.id.pairing_hint_row)));
        assertEquals(block.indexOfChild(activity.findViewById(R.id.pairing_hint_row)) + 1,
                block.indexOfChild(link));

        link.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals(context.getString(R.string.connect_help_title),
                shadowOf(dialog).getTitle().toString());

        String all = allText(dialog);
        assertTrue(all, all.contains("1. " + context.getString(R.string.connect_help_step_phone)));
        assertTrue(all, all.contains("2. " + context.getString(R.string.connect_help_step_pair)));
        assertTrue(all, all.contains("3. " + context.getString(R.string.connect_help_step_connect)));
        TextView pair = textView(dialog, "adb pair <ip>:<pairing-port>");
        TextView connect = textView(dialog, "adb connect <ip>:<port>");
        assertEquals(Typeface.MONOSPACE, pair.getTypeface());
        assertEquals(Typeface.MONOSPACE, connect.getTypeface());
        assertFalse("copy only through the button, which flags sensitive clips (#1066)",
                pair.isTextSelectable());
    }

    @Test
    public void theDialogHasTheDeveloperOptionsButtonAndClose() {
        MainActivity activity = openHome();
        activity.findViewById(R.id.connect_help).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();

        assertEquals(context.getString(R.string.connect_help_open_settings),
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals(context.getString(R.string.onboarding_close),
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertNull("closing starts nothing", shadowOf(activity).getNextStartedActivity());
    }

    @Test
    public void theButtonOpensAndroidsDeveloperOptions() {
        MainActivity activity = openHome();
        activity.findViewById(R.id.connect_help).performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();

        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, started.getAction());
    }

    @Test
    public void aDeviceWithoutThatScreenGetsTheNoAppFoundToast() {
        shadowOf((android.app.Application) context).checkActivities(true);
        MainActivity activity = openHome();
        activity.findViewById(R.id.connect_help).performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals(context.getString(R.string.settings_no_browser_found),
                ShadowToast.getTextOfLatestToast());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test
    @Config(fontScale = 1.3f)
    public void theStepsScrollSoTheyFitAtFontScale130() {
        MainActivity activity = openHome();
        activity.findViewById(R.id.connect_help).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();

        assertTrue(dialog.isShowing());
        assertTrue("the content scrolls", findScrollView(dialog.getWindow().getDecorView()) != null);
        assertNotNull(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
        assertNotNull(dialog.getButton(AlertDialog.BUTTON_NEGATIVE));
    }

    @Test
    public void theCommandsAreTheSameInEveryLanguage() {
        for (String language : new String[] {"de", "ar", "ja"}) {
            KeepADBPreferences.setAppLanguage(context, language);
            MainActivity activity = openHome();
            activity.findViewById(R.id.connect_help).performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(language, textView(dialog, "adb pair <ip>:<pairing-port>"));
            assertNotNull(language, textView(dialog, "adb connect <ip>:<port>"));
            dialog.dismiss();
        }
    }

    @Test
    public void theHelpClaimsNoPairingStateAndShowsNoCode() {
        MainActivity activity = openHome();
        activity.findViewById(R.id.connect_help).performClick();
        String all = allText(ShadowAlertDialog.getLatestAlertDialog());

        // #1119: the expiry note names the days from the system setting and step 2; it is the
        // one text with digits besides the step numbers.
        String note = KeepADBConnectHelp.expiryText(context);
        assertTrue(all, all.contains(note));
        // No digits but the step numbers: no pairing code, no port.
        String withoutNumbers = all.replace(note, "")
                .replace("1. ", "").replace("2. ", "").replace("3. ", "");
        assertFalse(withoutNumbers, withoutNumbers.matches("(?s).*\\d.*"));
        for (String state : new String[] {"is paired", "was paired", "not paired", "paired:"}) {
            assertFalse(state, all.contains(state));
        }
    }

    @Test
    public void theHelpSurvivesARotation() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        controller.get().findViewById(R.id.connect_help).performClick();
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());

        controller.recreate();
        AlertDialog again = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue("the help is open again", again.isShowing());
        assertNotNull(textView(again, "adb connect <ip>:<port>"));
    }

    // ---- From the setup assistant --------------------------------------------------------------------

    @Test
    public void theLastPageOfTheAssistantHasTheLinkAndEarlierPagesDoNot() {
        ActivityController<OnboardingActivity> controller =
                Robolectric.buildActivity(OnboardingActivity.class, OnboardingActivity.fullIntent(context))
                        .setup();
        controllers.add(controller);
        OnboardingActivity assistant = controller.get();
        assertNull("not on the intro", assistant.findViewById(R.id.onboarding_connect_help));

        int pages = OnboardingActivity.buildSteps().size();
        for (int i = 0; i < pages; i++) {
            assistant.findViewById(R.id.onboarding_next).performClick();
            assertNull("not on a step", assistant.findViewById(R.id.onboarding_connect_help));
        }
        assistant.findViewById(R.id.onboarding_next).performClick(); // the last page

        Button link = assistant.findViewById(R.id.onboarding_connect_help);
        assertNotNull("the summary has the link", link);
        assertEquals(context.getString(R.string.connect_help_link), link.getText().toString());
        link.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        assertNotNull(textView(dialog, "adb pair <ip>:<pairing-port>"));
    }

    // ---- Helpers -------------------------------------------------------------------------------------

    private MainActivity openHome() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(controller);
        return controller.get();
    }

    private static String allText(AlertDialog dialog) {
        StringBuilder out = new StringBuilder();
        collect(dialog.getWindow().getDecorView(), out);
        return out.toString();
    }

    private static void collect(View view, StringBuilder out) {
        if (view instanceof TextView && !(view instanceof Button)) {
            out.append(((TextView) view).getText()).append('\n');
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    private static TextView textView(AlertDialog dialog, String exactText) {
        return find(dialog.getWindow().getDecorView(), exactText);
    }

    private static TextView find(View view, String exactText) {
        if (view instanceof TextView && exactText.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView hit = find(group.getChildAt(i), exactText);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static ScrollView findScrollView(View view) {
        if (view instanceof ScrollView) return (ScrollView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ScrollView hit = findScrollView(group.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }
}
