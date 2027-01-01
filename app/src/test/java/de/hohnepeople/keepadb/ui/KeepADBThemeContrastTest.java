package de.hohnepeople.keepadb.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Color;

import de.hohnepeople.keepadb.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** #1464: the token values of the UI specification and the contrast of every pair in use. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBThemeContrastTest {
    private final Context dark = KeepADBThemeMode.DARK.wrap(RuntimeEnvironment.getApplication());
    private final Context light = KeepADBThemeMode.LIGHT.wrap(RuntimeEnvironment.getApplication());

    @Test
    public void tokensHaveTheSpecifiedValues() {
        assertToken(R.color.ui_base, "#181A1F", "#E1E5EB");
        assertToken(R.color.ui_panel, "#24272E", "#FFFFFF");
        assertToken(R.color.ui_soft, "#363941", "#E6EAF0");
        assertToken(R.color.ui_line, "#484C55", "#C8CFD8");
        assertToken(R.color.ui_ink, "#FAF9F5", "#202533");
        assertToken(R.color.ui_mut, "#BFC3CD", "#505868");
        assertToken(R.color.ui_acc, "#FFCF55", "#795000");
        assertToken(R.color.ui_btn, "#FFCF55", "#FFCF55");
        assertToken(R.color.ui_on, "#302300", "#302300");
        assertToken(R.color.ui_tint, "#433822", "#FFF1BD");
        assertToken(R.color.ui_green, "#8DE1B6", "#106542");
        assertToken(R.color.ui_warn, "#FFD0C9", "#821C18");
        assertToken(R.color.ui_bad, "#522420", "#FFE2DC");
    }

    @Test
    public void softPanelsHaveNeutralGradientAndCompactCorners() {
        for (Context look : new Context[]{dark, light}) {
            android.graphics.drawable.GradientDrawable panel =
                    (android.graphics.drawable.GradientDrawable) look.getDrawable(R.drawable.bg_panel);
            float density = look.getResources().getDisplayMetrics().density;
            assertEquals(11 * density, panel.getCornerRadius(), 0.51f);
            int[] stops = panel.getColors();
            assertTrue(stops != null && stops.length == 2);
            assertTrue(Color.luminance(stops[0]) > Color.luminance(stops[1]));
            assertEquals(look.getColor(R.color.ui_panel), stops[look == dark ? 1 : 0]);
            assertEquals(look.getColor(R.color.ui_soft), stops[look == dark ? 0 : 1]);
        }
    }

    private void assertToken(int color, String darkValue, String lightValue) {
        String name = dark.getResources().getResourceEntryName(color);
        assertEquals(name + " dark", Color.parseColor(darkValue), dark.getColor(color));
        assertEquals(name + " light", Color.parseColor(lightValue), light.getColor(color));
    }

    @Test
    public void textAndIconsReachFourPointFiveOnEverySurface() {
        for (Context look : new Context[]{dark, light}) {
            for (int surface : new int[]{R.color.ui_base, R.color.ui_panel, R.color.ui_soft,
                    R.color.ui_tint, R.color.ui_bad, R.color.ui_well}) {
                for (int text : new int[]{R.color.ui_ink, R.color.ui_mut, R.color.ui_acc,
                        R.color.ui_green, R.color.ui_warn}) {
                    assertContrast(look, text, surface, 4.5);
                }
            }
            assertContrast(look, R.color.ui_on, R.color.ui_btn, 4.5);
        }
    }

    /** WCAG 1.4.11: outlines that carry a shape or the focus. */
    @Test
    public void outlinesReachThreeOnTheSurfacesTheyDivide() {
        for (Context look : new Context[]{dark, light}) {
            for (int surface : new int[]{R.color.ui_base, R.color.ui_panel}) {
                assertContrast(look, R.color.ui_acc, surface, 3); // switch on, primary button
                assertContrast(look, R.color.ui_mut, surface, 3); // switch off, input field
                assertContrast(look, R.color.ui_ink, surface, 3); // focus
            }
        }
    }

    private void assertContrast(Context look, int text, int surface, double minimum) {
        double a = Color.luminance(look.getColor(text));
        double b = Color.luminance(look.getColor(surface));
        double ratio = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        assertTrue((look == dark ? "dark " : "light ")
                + look.getResources().getResourceEntryName(text) + " on "
                + look.getResources().getResourceEntryName(surface) + ": " + ratio, ratio >= minimum);
    }
}
