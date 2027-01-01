package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.text.Layout;
import android.text.TextDirectionHeuristics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * #1307: prose views use {@link View#TEXT_DIRECTION_LOCALE} so RTL strings starting with ASCII
 * product or protocol terms ("Wifi-ADB", "KeepADB", "Webhook", "USB", "ADB") keep RTL paragraph
 * direction, while technical views (commands, URLs, tokens, endpoints, ports) stay explicitly LTR.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "ur")
public class KeepADBRtlTextDirectionTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Context context;
    private final List<ActivityController<?>> controllers = new ArrayList<>();

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        shadowOf((Application) context).grantPermissions(
                Manifest.permission.WRITE_SECURE_SETTINGS,
                Manifest.permission.POST_NOTIFICATIONS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE)
                .edit().clear().commit();
        KeepADBOnboarding.markCompleted(context);
        KeepADBNetwork.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADB.resetForTesting(context);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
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
        controllers.clear();
        KeepADBNetwork.resetForTesting();
        KeepADBEndpointCoordinator.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE)
                .edit().clear().commit();
        KeepADB.resetForTesting();
    }

    private <T extends Activity> T start(Class<T> clazz) {
        ActivityController<T> controller = Robolectric.buildActivity(clazz).setup();
        controllers.add(controller);
        return controller.get();
    }

    private <T extends Activity> T start(Class<T> clazz, Intent intent) {
        ActivityController<T> controller = Robolectric.buildActivity(clazz, intent).setup();
        controllers.add(controller);
        return controller.get();
    }

    @Test
    public void proseViewsAcrossActivitiesUseLocaleTextDirection() {
        MainActivity main = start(MainActivity.class);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.home_network_row));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.endpoint));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.keep_alive_toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.keep_alive_subtext));

        SettingsActivity settings = start(SettingsActivity.class);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                settings.findViewById(R.id.settings_hide_notification_subtext));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                settings.findViewById(R.id.settings_automation_toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                settings.findViewById(R.id.settings_fixed_port_toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                settings.findViewById(R.id.settings_webhook_header_toggle));

        ProtectionActivity protection = start(ProtectionActivity.class);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                protection.findViewById(R.id.protection_automatic_heading));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                protection.findViewById(R.id.settings_untrusted_shutdown_toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                protection.findViewById(R.id.settings_open_network_shutdown_toggle));

        OnboardingActivity onboarding = start(OnboardingActivity.class,
                OnboardingActivity.fullIntent(context));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                onboarding.findViewById(R.id.onboarding_page_title));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                onboarding.findViewById(R.id.onboarding_page_question));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                onboarding.findViewById(R.id.onboarding_advice_text));

        NetworkListActivity networks = start(NetworkListActivity.class,
                NetworkListActivity.intent(context));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE,
                networks.findViewById(R.id.network_list_title));

        TextView onboardingBody = OnboardingActionSteps.body(main,
                "Wifi-ADB آن کریں اور جاری رکھیں۔");
        measureAndLayout(onboardingBody);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, onboardingBody);

        TextView uiKitText = KeepADBUiKit.text(main,
                "KeepADB وائی فائی ڈیبگنگ چالو رکھتا ہے۔", 14, R.color.night_text);
        measureAndLayout(uiKitText);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, uiKitText);

        TextView uiKitBadge = KeepADBUiKit.badge(main, "Webhook",
                R.drawable.bg_badge_neutral, R.color.night_muted);
        measureAndLayout(uiKitBadge);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, uiKitBadge);
    }

    @Test
    public void asciiPrefixedRtlStringsResolveToRtlInUrdu() {
        MainActivity main = start(MainActivity.class);
        assertResolvesToRtl(main, "Wifi-ADB آن کریں۔");
        assertResolvesToRtl(main, "KeepADB کو پس منظر میں چلائیں۔");
        assertResolvesToRtl(main, "Webhook کی ترتیبات محفوظ کریں۔");
    }

    @Test
    @Config(sdk = 34, qualifiers = "fa")
    public void asciiPrefixedRtlStringsResolveToRtlInPersian() {
        MainActivity main = start(MainActivity.class);
        TextView subtext = main.findViewById(R.id.keep_alive_subtext);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, subtext);
        assertResolvesToRtl(main, "Wifi-ADB را روشن کنید.");
    }

    @Test
    @Config(sdk = 34, qualifiers = "ar")
    public void asciiPrefixedRtlStringsResolveToRtlInArabic() {
        MainActivity main = start(MainActivity.class);
        TextView subtext = main.findViewById(R.id.keep_alive_subtext);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, subtext);
        assertResolvesToRtl(main, "KeepADB يحافظ على تفعيل تصحيح الأخطاء اللاسلكي.");
    }

    @Test
    @Config(sdk = 34, qualifiers = "ur-sw600dp")
    public void wideMainLayoutSwitchesUseLocaleTextDirection() {
        MainActivity main = start(MainActivity.class);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.toggle));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, main.findViewById(R.id.keep_alive_toggle));
    }

    @Test
    public void technicalViewsKeepExplicitLtrDirection() {
        SettingsActivity settings = start(SettingsActivity.class);
        assertTextDirection(View.TEXT_DIRECTION_LTR,
                settings.findViewById(R.id.settings_website_link));
        assertTextDirection(View.TEXT_DIRECTION_LTR,
                settings.findViewById(R.id.settings_automation_token));
        assertTextDirection(View.TEXT_DIRECTION_LTR,
                settings.findViewById(R.id.settings_webhook_url));
        assertTextDirection(View.TEXT_DIRECTION_LTR,
                settings.findViewById(R.id.settings_webhook_url_masked));
        assertTextDirection(View.TEXT_DIRECTION_LTR,
                settings.findViewById(R.id.settings_fixed_port_port));

        // Reset dialog commands view is monospace LTR; its checkboxes stay locale-directed.
        settings.findViewById(R.id.settings_reset_app).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog resetDialog = settings.getActiveResetAppDialog();
        assertNotNull("reset dialog opened", resetDialog);
        View resetRoot = resetDialog.getWindow().getDecorView();
        ((android.widget.CheckBox) resetRoot.findViewWithTag(
                de.hohnepeople.keepadb.selfpair.RevokeItem.SYSTEM_PERMISSION)).performClick();
        measureAndLayout(resetRoot);
        TextView resetCommands = findTextContaining(resetRoot, "adb shell pm revoke");
        assertNotNull("reset dialog shows revoke command", resetCommands);
        assertTextDirection(View.TEXT_DIRECTION_LTR, resetCommands);
        CheckBox resetBox = findFirstCheckBox(resetRoot);
        assertNotNull("reset dialog shows revoke checkbox", resetBox);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, resetBox);
        resetDialog.dismiss();

        // Onboarding system permission help: USB grant command and setup URL stay LTR.
        shadowOf((Application) context).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        OnboardingActivity permissions = start(OnboardingActivity.class,
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS));
        View permRoot = permissions.getWindow().getDecorView();
        openFold(permRoot, permissions.getString(R.string.selfpair_computer_toggle));
        shadowOf(Looper.getMainLooper()).idle();
        measureAndLayout(permRoot);
        TextView grantCommand = findTextContaining(permRoot, "adb shell pm grant");
        assertNotNull("onboarding shows grant command", grantCommand);
        assertTextDirection(View.TEXT_DIRECTION_LTR, grantCommand);

        openFold(permRoot, permissions.getString(R.string.onboarding_perm_browser_toggle));
        shadowOf(Looper.getMainLooper()).idle();
        measureAndLayout(permRoot);
        TextView setupUrl = findTextContaining(permRoot, "keepadb.roteson.de/setup");
        assertNotNull("onboarding shows browser setup URL", setupUrl);
        assertTextDirection(View.TEXT_DIRECTION_LTR, setupUrl);
    }

    @Test
    public void widgetLayoutsSetLocaleOnProseAndLtrOnTechnicalSamples() {
        LayoutInflater inflater = LayoutInflater.from(context);

        View panel = inflater.inflate(R.layout.widget_root_panel, null);
        measureAndLayout(panel);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, panel.findViewById(R.id.widget_status_text));

        View hero = inflater.inflate(R.layout.widget_ctl_hero_l, null);
        measureAndLayout(hero);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, hero.findViewById(R.id.widget_tile_label));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, hero.findViewById(R.id.widget_tile_state));
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, hero.findViewById(R.id.widget_tile_port));

        View previewControl = inflater.inflate(R.layout.widget_preview_control, null);
        measureAndLayout(previewControl);
        TextView samplePort = findTextContaining(previewControl, ":38203");
        assertNotNull("control preview port sample", samplePort);
        assertTextDirection(View.TEXT_DIRECTION_LTR, samplePort);

        View previewOverview = inflater.inflate(R.layout.widget_preview_overview, null);
        measureAndLayout(previewOverview);
        TextView sampleEndpoint = findTextContaining(previewOverview, "10.0.0.20:38203");
        assertNotNull("overview preview endpoint sample", sampleEndpoint);
        assertTextDirection(View.TEXT_DIRECTION_LTR, sampleEndpoint);
    }

    private static void assertResolvesToRtl(Activity activity, String sample) {
        TextView view = OnboardingActionSteps.body(activity, sample);
        measureAndLayout(view);
        assertTextDirection(View.TEXT_DIRECTION_LOCALE, view);
        assertTrue("LOCALE heuristic resolves RTL for " + sample,
                TextDirectionHeuristics.LOCALE.isRtl(sample, 0, sample.length()));
        Layout layout = view.getLayout();
        assertNotNull("TextView must produce a Layout", layout);
        assertEquals("paragraph direction must be RTL for " + sample,
                Layout.DIR_RIGHT_TO_LEFT, layout.getParagraphDirection(0));
    }

    private static void measureAndLayout(View view) {
        int widthSpec = View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        view.measure(widthSpec, heightSpec);
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private static void assertTextDirection(int expected, View view) {
        assertNotNull("expected non-null view", view);
        assertEquals(expected, view.getTextDirection());
    }

    private static TextView findTextContaining(View root, String needle) {
        if (root instanceof TextView) {
            CharSequence text = ((TextView) root).getText();
            if (text != null && text.toString().contains(needle)) {
                return (TextView) root;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView hit = findTextContaining(group.getChildAt(i), needle);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static CheckBox findFirstCheckBox(View root) {
        if (root instanceof CheckBox) return (CheckBox) root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                CheckBox hit = findFirstCheckBox(group.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean openFold(View root, String label) {
        if (root instanceof TextView && !(root instanceof Button)
                && ((TextView) root).getText().toString().startsWith(label)) {
            return root.performClick();
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (openFold(group.getChildAt(i), label)) return true;
            }
        }
        return false;
    }
}
