package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;

/**
 * Issue #837: deterministic verification of WCAG 2.1 relative luminance contrast ratios
 * for bg_btn_primary in normal, focused, and pressed states across all button text colors
 * and button usages in KeepADB.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ButtonContrastTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
    }

    /**
     * WCAG 2.1 relative luminance calculation:
     * https://www.w3.org/WAI/GL/wiki/Relative_luminance
     */
    public static double relativeLuminance(int color) {
        return 0.2126 * linearComponent(Color.red(color) / 255.0)
                + 0.7152 * linearComponent(Color.green(color) / 255.0)
                + 0.0722 * linearComponent(Color.blue(color) / 255.0);
    }

    private static double linearComponent(double component) {
        return component <= 0.04045 ? component / 12.92
                : Math.pow((component + 0.055) / 1.055, 2.4);
    }

    /**
     * WCAG 2.1 contrast ratio: (L1 + 0.05) / (L2 + 0.05) where L1 is the lighter color.
     */
    public static double contrastRatio(int first, int second) {
        double firstLum = relativeLuminance(first);
        double secondLum = relativeLuminance(second);
        double lighter = Math.max(firstLum, secondLum);
        double darker = Math.min(firstLum, secondLum);
        return (lighter + 0.05) / (darker + 0.05);
    }

    @Test
    public void relativeLuminanceKnownReferenceValues() {
        assertEquals(0.0, relativeLuminance(Color.BLACK), 0.0001);
        assertEquals(1.0, relativeLuminance(Color.WHITE), 0.0001);
        assertEquals(21.0, contrastRatio(Color.BLACK, Color.WHITE), 0.01);
    }

    @Test
    public void primaryButtonFocusIndicatorHasHighContrast() {
        int ring = context.getColor(R.color.ui_ink);
        int panel = context.getColor(R.color.panel);
        int ground = context.getColor(R.color.ground);

        // WCAG 2.1 Non-text contrast (1.4.11) requires >= 3.0:1 for focus indicators
        double ratioAgainstPanel = contrastRatio(ring, panel);
        double ratioAgainstGround = contrastRatio(ring, ground);

        // The ring keeps a gap to the yellow fill, so only the surface around it counts.
        assertTrue("Focus indicator stroke against panel surface must meet >= 3.0:1 (was " + ratioAgainstPanel + ")",
                ratioAgainstPanel >= 3.0);
        assertTrue("Focus indicator stroke against ground surface must meet >= 3.0:1 (was " + ratioAgainstGround + ")",
                ratioAgainstGround >= 3.0);
    }

    @Test
    public void primaryButtonDrawableStateResolvesExpectedColorsAndContrast() {
        Drawable drawable = context.getDrawable(R.drawable.bg_btn_primary);
        assertNotNull(drawable);
        assertTrue(drawable instanceof StateListDrawable);

        int onButton = context.getColor(R.color.ui_on);
        int yellow = context.getColor(R.color.ui_btn);

        // #895: a real button always carries its enabled flag; an empty state set is disabled.
        int[] enabledState = new int[]{android.R.attr.state_enabled};
        drawable.setState(enabledState);
        int defaultColor = extractSolidColor(drawable.getCurrent(), enabledState);
        assertEquals(yellow, defaultColor);
        assertTrue(contrastRatio(onButton, defaultColor) >= 4.5);

        // Focused state
        int[] focusedState = new int[]{android.R.attr.state_enabled, android.R.attr.state_focused};
        drawable.setState(focusedState);
        int focusedColor = extractSolidColor(drawable.getCurrent(), focusedState);
        assertEquals(yellow, focusedColor);
        assertTrue(contrastRatio(onButton, focusedColor) >= 4.5);

        // Pressed state
        int[] pressedState = new int[]{android.R.attr.state_enabled, android.R.attr.state_pressed};
        drawable.setState(pressedState);
        int pressedColor = extractSolidColor(drawable.getCurrent(), pressedState);
        assertEquals(yellow, pressedColor);
        assertTrue(contrastRatio(onButton, pressedColor) >= 4.5);

        // Focused and pressed state
        int[] focusedPressedState = new int[]{android.R.attr.state_enabled, android.R.attr.state_focused,
                android.R.attr.state_pressed};
        drawable.setState(focusedPressedState);
        int focusedPressedColor = extractSolidColor(drawable.getCurrent(), focusedPressedState);
        assertEquals(yellow, focusedPressedColor);
        assertTrue(contrastRatio(onButton, focusedPressedColor) >= 4.5);

        // #895: disabled, the surface goes dark and the label muted, still readable.
        drawable.setState(new int[]{});
        int disabledColor = extractSolidColor(drawable.getCurrent(), new int[]{});
        assertEquals(context.getColor(R.color.panel), disabledColor);
        int disabledText = context.getColorStateList(R.color.btn_text_primary)
                .getColorForState(new int[]{}, 0);
        assertEquals(context.getColor(R.color.night_muted), disabledText);
        assertTrue(contrastRatio(disabledText, disabledColor) >= 4.5);

        // Codex review: disabled wins over a focus or press the button still carries.
        for (int[] state : new int[][]{{android.R.attr.state_focused},
                {android.R.attr.state_pressed},
                {android.R.attr.state_focused, android.R.attr.state_pressed}}) {
            for (int background : new int[]{R.drawable.bg_btn_primary, R.drawable.bg_btn_secondary}) {
                Drawable button = context.getDrawable(background);
                button.setState(state);
                assertEquals(context.getColor(R.color.panel),
                        extractSolidColor(button.getCurrent(), state));
            }
        }
    }

    @Test
    public void allLayoutButtonsUsingPrimaryBackgroundUseTheOnButtonTextColor() throws Exception {
        int onButton = context.getColor(R.color.ui_on);
        LayoutInflater inflater = LayoutInflater.from(context);

        int[] layouts = {
                R.layout.activity_main,
                R.layout.activity_settings,
                R.layout.activity_onboarding,
                R.layout.dialog_force_mode,
                R.layout.view_force_panel,
                R.layout.view_home_warning,
                R.layout.view_network_decision,
                R.layout.view_webhook_form
        };

        java.util.List<Integer> all = new java.util.ArrayList<>();
        for (int layoutId : layouts) all.add(layoutId);
        // #1441: the Settings add their pages in code, so the page layouts are not in the list above.
        for (java.lang.reflect.Field field : R.layout.class.getFields()) {
            if (field.getName().matches("(page|view)_settings_.*")) all.add(field.getInt(null));
        }
        assertTrue(all.size() > layouts.length);
        for (int layoutId : all) {
            android.widget.FrameLayout container = new android.widget.FrameLayout(context);
            View root = inflater.inflate(layoutId, container, true);
            assertPrimaryButtonsHaveSafeContrast(root, onButton);
        }
    }

    @Test
    public void dynamicallyCreatedButtonsUseSafeTextColorForPrimaryBackground() throws Exception {
        int onButton = context.getColor(R.color.ui_on);

        MainActivity main = Robolectric.buildActivity(MainActivity.class).setup().get();

        // The network list's stacked button (#1051: NetworkListViews over KeepADBUiKit)
        Button primaryStacked = new NetworkListViews(main).stackedButton("Trust", true, null);
        assertNotNull(primaryStacked);
        assertEquals(onButton, primaryStacked.getCurrentTextColor());
        assertTrue(contrastRatio(primaryStacked.getCurrentTextColor(), context.getColor(R.color.ui_btn)) >= 4.5);

        // OnboardingActionSteps actionButton
        Method actionBtnMethod = OnboardingActionSteps.class.getDeclaredMethod(
                "actionButton", android.app.Activity.class, String.class, boolean.class, View.OnClickListener.class);
        actionBtnMethod.setAccessible(true);

        Button primaryAction = (Button) actionBtnMethod.invoke(null, main, "Action", true, null);
        assertNotNull(primaryAction);
        assertEquals(onButton, primaryAction.getCurrentTextColor());
        assertTrue(contrastRatio(primaryAction.getCurrentTextColor(), context.getColor(R.color.ui_btn)) >= 4.5);
    }

    private void assertPrimaryButtonsHaveSafeContrast(View view, int expectedColor) {
        if (view instanceof Button) {
            Button button = (Button) view;
            Drawable bg = button.getBackground();
            if (bg instanceof StateListDrawable) {
                // If it resolves to ui_btn in default state, it is bg_btn_primary
                int[] enabled = new int[]{android.R.attr.state_enabled};
                bg.setState(enabled);
                int color = extractSolidColor(bg.getCurrent(), enabled);
                if (color == context.getColor(R.color.ui_btn)) {
                    int textColor = button.getCurrentTextColor();
                    assertEquals("Button " + resourceName(button) + " must use ui_on as text color",
                            expectedColor, textColor);
                    assertTrue(contrastRatio(textColor, context.getColor(R.color.ui_btn)) >= 4.5);
                }
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                assertPrimaryButtonsHaveSafeContrast(group.getChildAt(i), expectedColor);
            }
        }
    }

    private String resourceName(View view) {
        try {
            return context.getResources().getResourceEntryName(view.getId());
        } catch (Exception e) {
            return String.valueOf(view.getId());
        }
    }

    private int extractSolidColor(Drawable current, int[] state) {
        if (current instanceof ColorDrawable) {
            return ((ColorDrawable) current).getColor();
        }
        if (current instanceof GradientDrawable) {
            ColorStateList csl = ((GradientDrawable) current).getColor();
            if (csl != null) {
                return csl.getColorForState(state, csl.getDefaultColor());
            }
        }
        if (current instanceof LayerDrawable) { // #1464: the focus ring around the button
            LayerDrawable layers = (LayerDrawable) current;
            return extractSolidColor(layers.getDrawable(layers.getNumberOfLayers() - 1), state);
        }
        throw new IllegalArgumentException("Cannot extract solid color from drawable: " + current);
    }
}
