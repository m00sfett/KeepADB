package de.hohnepeople.keepadb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AdaptiveWidthTest {
    @Test public void columnsUseWidthDividedByTextScale() {
        assertFalse(AdaptiveWidth.twoColumns(599, 1f));
        assertTrue(AdaptiveWidth.twoColumns(600, 1f));
        assertFalse(AdaptiveWidth.twoColumns(800, 1.5f));
        assertTrue(AdaptiveWidth.twoColumns(1200, 2f));
        assertFalse(AdaptiveWidth.twoColumns(1199, 2f));
    }
}
