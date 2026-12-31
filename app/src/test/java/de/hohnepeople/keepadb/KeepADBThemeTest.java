package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.RadioButton;

import de.hohnepeople.keepadb.ui.KeepADBThemeMode;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** #1464: the theme choice, its default for new and existing installations, and its effect. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBThemeTest {
    private static final int DARK_BASE = 0xFF141210;
    private static final int LIGHT_BASE = 0xFFF3F0ED;

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    @Config(sdk = {30, 32}, qualifiers = "en-notnight")
    public void explicitThemeKeepsTheSelectedAppLanguageOnResume() {
        for (String tag : List.of("de", "ar")) {
            KeepADBPreferences.setAppLanguage(context, tag);
            for (KeepADBThemeMode mode : KeepADBThemeMode.values()) {
                KeepADBPreferences.setThemeMode(context, mode);
                Context screen = KeepADBTheme.wrapScreen(context);
                Configuration config = screen.getResources().getConfiguration();
                assertEquals(mode.name(), tag, config.getLocales().get(0).getLanguage());
                assertEquals(tag.equals("ar") ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR,
                        config.getLayoutDirection());
                assertTrue(KeepADBLocaleHelper.isSelectedLanguageApplied(screen));
                assertTrue(mode.isAppliedTo(screen));
            }
        }
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private void firstStart() {
        ((KeepADBApplication) RuntimeEnvironment.getApplication()).onCreate();
    }

    // --- Default ---------------------------------------------------------------------------------

    @Test
    public void aNewInstallationFollowsAndroidAndKeepsTheOtherFirstStartDefaults() {
        prefs().edit().clear().commit();
        firstStart();
        firstStart(); // the second start sees a filled file and must not call it an update

        assertEquals(KeepADBThemeMode.SYSTEM, KeepADBPreferences.getThemeMode(context));
        assertTrue("#997", KeepADBPreferences.isOpenNetworkShutdownEnabled(context));
        assertTrue("#1139", KeepADBTrustedNetwork.isSecurityCheckEnabled(context));
        assertFalse("#904", KeepADBPreferences.isNotificationPrivacyEnabled(context));
        assertFalse("#1184", KeepADBOnboarding.isExistingInstall(context));
    }

    @Test
    public void anUpdateStaysDarkUntilTheUserChanges() {
        prefs().edit().clear().putBoolean("keep_alive_enabled", true).commit();
        firstStart();

        assertEquals(KeepADBThemeMode.DARK, KeepADBPreferences.getThemeMode(context));
        assertFalse("#997", KeepADBPreferences.isOpenNetworkShutdownEnabled(context));
        assertFalse("#1139", KeepADBTrustedNetwork.isSecurityCheckEnabled(context));
        assertTrue("#904", KeepADBPreferences.isNotificationPrivacyEnabled(context));
        assertTrue("#1184", KeepADBOnboarding.isExistingInstall(context));

        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.LIGHT);
        firstStart();
        assertEquals("a later start keeps the choice", KeepADBThemeMode.LIGHT,
                KeepADBPreferences.getThemeMode(context));
    }

    /** A 1.18 installation whose user never changed anything holds only the first-start markers. */
    @Test
    public void anUpdateWithoutAnyChangedSettingStaysDark() {
        prefs().edit().clear()
                .putBoolean("open_network_shutdown_enabled", true)
                .putBoolean("trusted_network_security_check", true)
                .putBoolean("privacy_split_initialized", true)
                .putBoolean("onboarding_existing_install", false).commit();
        firstStart();

        assertEquals(KeepADBThemeMode.DARK, KeepADBPreferences.getThemeMode(context));
    }

    @Test
    public void anUnknownStoredValueFollowsAndroid() {
        prefs().edit().putString("app_theme", "sepia").commit();
        assertEquals(KeepADBThemeMode.SYSTEM, KeepADBPreferences.getThemeMode(context));
    }

    // --- Effect ----------------------------------------------------------------------------------

    private static int base(Activity activity) {
        TypedValue value = new TypedValue();
        assertTrue(activity.getTheme().resolveAttribute(android.R.attr.windowBackground, value, true));
        return activity.getColor(value.resourceId);
    }

    private static boolean lightBars(Activity activity) {
        TypedValue value = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.windowLightStatusBar, value, true);
        return value.data != 0;
    }

    private void assertLook(KeepADBThemeMode mode, int expectedBase) {
        KeepADBPreferences.setThemeMode(context, mode);
        for (Class<? extends Activity> screen : List.of(MainActivity.class, SettingsActivity.class,
                ProtectionActivity.class, NetworkListActivity.class, WarningsActivity.class,
                ReportHistoryActivity.class)) {
            Activity activity = Robolectric.buildActivity(screen).create().get();
            assertEquals(screen.getSimpleName() + " " + mode, expectedBase, base(activity));
            assertEquals("system bars " + mode, expectedBase == LIGHT_BASE, lightBars(activity));
        }
    }

    @Test
    @Config(qualifiers = "notnight")
    public void theChoiceDecidesWhileAndroidIsLight() {
        assertLook(KeepADBThemeMode.DARK, DARK_BASE);
        assertLook(KeepADBThemeMode.LIGHT, LIGHT_BASE);
        assertLook(KeepADBThemeMode.SYSTEM, LIGHT_BASE);
    }

    @Test
    @Config(qualifiers = "night")
    public void theChoiceDecidesWhileAndroidIsDark() {
        assertLook(KeepADBThemeMode.DARK, DARK_BASE);
        assertLook(KeepADBThemeMode.LIGHT, LIGHT_BASE);
        assertLook(KeepADBThemeMode.SYSTEM, DARK_BASE);
    }

    @Test
    public void theLookLeavesTheFontSizeAlone() {
        RuntimeEnvironment.setFontScale(1.5f);
        Configuration config = KeepADBThemeMode.DARK.wrap(context).getResources().getConfiguration();
        assertEquals(1.5f, config.fontScale, 0f);
    }

    @Test
    @Config(qualifiers = "notnight")
    public void dialogsFollowTheChoice() {
        for (KeepADBThemeMode mode : List.of(KeepADBThemeMode.DARK, KeepADBThemeMode.LIGHT)) {
            KeepADBPreferences.setThemeMode(context, mode);
            Activity activity = Robolectric.buildActivity(SettingsActivity.class).create().get();
            Context dialog = new AlertDialog.Builder(activity).create().getContext();
            TypedValue surface = new TypedValue();
            assertTrue(dialog.getTheme().resolveAttribute(
                    android.R.attr.colorBackground, surface, true));
            assertEquals(activity.getColor(R.color.ui_panel), surface.data);
            TypedValue accent = new TypedValue();
            assertTrue(dialog.getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true));
            assertEquals(activity.getColor(R.color.ui_acc), accent.data);
        }
    }

    /** A screen that takes only the language would keep Android's look. */
    @Test
    public void everyScreenTakesTheChoice() throws IOException {
        Path root = Paths.get("src/main/java/de/hohnepeople/keepadb");
        if (!Files.exists(root)) root = Paths.get("app").resolve(root);
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith("Activity.java"))
                    .collect(Collectors.toList())) {
                String source = new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8);
                if (!source.contains("attachBaseContext")) continue;
                assertTrue(file.toString(), source.contains("KeepADBTheme.wrapScreen("));
            }
        }
    }

    // --- Choosing --------------------------------------------------------------------------------

    private static void choose(Activity settings, int id) {
        ((RadioButton) settings.findViewById(id)).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void settingsShowsAndStoresTheChoice() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
        Activity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertTrue(((RadioButton) settings.findViewById(R.id.theme_dark)).isChecked());

        choose(settings, R.id.theme_light);
        assertEquals("light", prefs().getString("app_theme", null));
        assertEquals("Android redraws the screens and the starting window", UiModeManager.MODE_NIGHT_NO,
                shadowOf(settings.getSystemService(UiModeManager.class)).getApplicationNightMode());

        choose(settings, R.id.theme_system);
        assertEquals("system", prefs().getString("app_theme", null));
        assertEquals("AUTO hands the look back to Android", UiModeManager.MODE_NIGHT_AUTO,
                shadowOf(settings.getSystemService(UiModeManager.class)).getApplicationNightMode());
    }

    @Test
    public void theFirstStartAfterAnUpdateTellsAndroid() {
        prefs().edit().clear().putBoolean("keep_alive_enabled", true).commit();
        firstStart();
        assertEquals(UiModeManager.MODE_NIGHT_YES,
                shadowOf(context.getSystemService(UiModeManager.class)).getApplicationNightMode());
    }

    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11SettingsRedrawsAtOnceAndKeepsInputCardsAndFocus() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity before = controller.get();
        before.findViewById(R.id.settings_webhook_header).performClick();
        before.findViewById(R.id.settings_misc_header).performClick();
        ((EditText) before.findViewById(R.id.settings_webhook_url)).setText("https://half.exam");
        assertTrue(before.findViewById(R.id.theme_light).requestFocus());

        choose(before, R.id.theme_light);

        SettingsActivity after = controller.get();
        assertNotSame(before, after);
        assertEquals(LIGHT_BASE, base(after));
        assertEquals("https://half.exam",
                ((EditText) after.findViewById(R.id.settings_webhook_url)).getText().toString());
        assertEquals(View.VISIBLE, after.findViewById(R.id.settings_misc_body).getVisibility());
        assertTrue(after.findViewById(R.id.theme_light).isFocused());
        assertTrue(((RadioButton) after.findViewById(R.id.theme_light)).isChecked());
        assertEquals("redrawing chooses nothing", "light", prefs().getString("app_theme", null));
    }

    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11AScreenBehindSettingsIsRedrawnOnReturn() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
        ActivityController<ProtectionActivity> controller =
                Robolectric.buildActivity(ProtectionActivity.class).setup();
        ProtectionActivity before = controller.get();
        controller.pause().stop();
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.LIGHT);

        controller.restart().start().resume();
        shadowOf(Looper.getMainLooper()).idle();
        ProtectionActivity after = controller.get();
        assertNotSame(before, after);
        assertEquals(LIGHT_BASE, base(after));

        controller.pause().stop().restart().start().resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertSame("an unchanged look redraws nothing", after, controller.get());
    }

    /** Multi-window: a screen next to Settings is started all the time, so no start redraws it. */
    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11AChoiceRedrawsEveryVisibleScreen() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
        ActivityController<ProtectionActivity> beside =
                Robolectric.buildActivity(ProtectionActivity.class).setup();
        ProtectionActivity before = beside.get();
        ActivityController<SettingsActivity> settings =
                Robolectric.buildActivity(SettingsActivity.class).setup();

        choose(settings.get(), R.id.theme_light);

        assertEquals(LIGHT_BASE, base(settings.get()));
        assertNotSame(before, beside.get());
        assertEquals(LIGHT_BASE, base(beside.get()));
    }

    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11AStaleScreenIsRedrawnOnResume() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
        ActivityController<ProtectionActivity> controller =
                Robolectric.buildActivity(ProtectionActivity.class).setup();
        ProtectionActivity before = controller.get();
        controller.pause();
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.LIGHT);

        controller.resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotSame(before, controller.get());
        assertEquals(LIGHT_BASE, base(controller.get()));
    }

    /** Recreating one of these would drop a pending unlock, toggle or profile write. */
    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11AnInvisibleScreenIsNeverRedrawn() {
        for (Class<? extends Activity> type : List.of(KeepADBServiceStartActivity.class,
                KeepADBToggleShortcutActivity.class, KeepADBTimerShortcutActivity.class)) {
            KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.DARK);
            ActivityController<? extends Activity> controller =
                    Robolectric.buildActivity(type).create().start();
            Activity before = controller.get();
            choose(Robolectric.buildActivity(SettingsActivity.class).setup().get(), R.id.theme_light);
            assertSame(type.getSimpleName(), before, controller.get());

            controller.stop().restart().start();
            shadowOf(Looper.getMainLooper()).idle();
            assertSame(type.getSimpleName(), before, controller.get());
            assertFalse(type.getSimpleName(), before.isFinishing());
        }
    }

    @Test
    @Config(sdk = 30, qualifiers = "notnight")
    public void onAndroid11AChoiceThatChangesNothingDoesNotRedraw() {
        KeepADBPreferences.setThemeMode(context, KeepADBThemeMode.LIGHT);
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity before = controller.get();
        choose(before, R.id.theme_system);
        assertSame(before, controller.get());
        assertEquals("system", prefs().getString("app_theme", null));
    }

    // --- Widgets ---------------------------------------------------------------------------------

    /** The launcher draws the widgets with its own look, so nothing they use may depend on one. */
    @Test
    public void widgetColorsAreTheSameInBothLooks() throws Exception {
        Context light = KeepADBThemeMode.LIGHT.wrap(context);
        Context dark = KeepADBThemeMode.DARK.wrap(context);
        int checked = 0;
        for (java.lang.reflect.Field field : R.color.class.getFields()) {
            if (!field.getName().startsWith("widget_") && !field.getName().equals("notification_force")) continue;
            assertEquals(field.getName(), dark.getColor(field.getInt(null)), light.getColor(field.getInt(null)));
            checked++;
        }
        assertTrue(checked > 15);

        Path res = Paths.get("src/main/res");
        if (!Files.exists(res)) res = Paths.get("app").resolve(res);
        try (Stream<Path> files = Files.walk(res)) {
            for (Path file : files.filter(f -> f.getFileName().toString().matches(".*widget_.*\\.xml")
                    && !f.getFileName().toString().equals("activity_widget_config.xml")).collect(Collectors.toList())) {
                assertFalse(file + " uses a color of the app theme",
                        new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8).matches("(?s).*@color/(?!widget_).*"));
            }
        }
    }

    private static <T extends View> void collect(View view, Class<T> type, List<T> found) {
        if (type.isInstance(view)) found.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, found);
        }
    }

    @Test
    public void theThreeChoicesAreOneRadioGroupWithoutTheirOwnStoredState() {
        Activity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        List<RadioButton> choices = new java.util.ArrayList<>();
        collect(settings.findViewById(R.id.settings_theme_choice), RadioButton.class, choices);
        assertEquals(3, choices.size());
        assertEquals(1, choices.stream().filter(RadioButton::isChecked).count());
        for (RadioButton choice : choices) assertFalse(choice.isSaveEnabled());
    }
}
