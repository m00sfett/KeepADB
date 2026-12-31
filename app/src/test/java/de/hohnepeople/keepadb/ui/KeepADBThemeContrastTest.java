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
        assertToken(R.color.ui_base, "#141210", "#f3f0ed");
        assertToken(R.color.ui_panel, "#231f1c", "#ffffff");
        assertToken(R.color.ui_soft, "#332d27", "#eae5df");
        assertToken(R.color.ui_line, "#423c36", "#e4ddd6");
        assertToken(R.color.ui_ink, "#fcf8f2", "#211b16");
        assertToken(R.color.ui_mut, "#c2b9ae", "#635c54");
        assertToken(R.color.ui_acc, "#ffd21f", "#765200");
        assertToken(R.color.ui_btn, "#ffd21f", "#ffd21f");
        assertToken(R.color.ui_on, "#302300", "#302300");
        assertToken(R.color.ui_tint, "#433822", "#fff1bd");
        assertToken(R.color.ui_green, "#99d69c", "#256338");
        assertToken(R.color.ui_warn, "#ffd0c9", "#821c18");
        assertToken(R.color.ui_bad, "#522420", "#ffe2dc");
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
                    R.color.ui_tint, R.color.ui_bad}) {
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
