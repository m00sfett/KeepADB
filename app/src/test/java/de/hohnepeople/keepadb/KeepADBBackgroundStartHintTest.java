package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import android.app.ForegroundServiceStartNotAllowedException;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/**
 * Unit tests for #1103: scoped cancellation and rate-limiting of the refused-background-start
 * hint toast in {@link KeepADBService}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBBackgroundStartHintTest {

    private Context refusingContext;
    private String expectedToastText;

    @Before
    public void setUp() {
        KeepADBService.resetBackgroundStartHintForTests();
        ShadowToast.reset();
        Context app = RuntimeEnvironment.getApplication();
        expectedToastText = app.getString(R.string.keep_alive_background_start_refused_toast);
        refusingContext = new ContextWrapper(app) {
            @Override
            public ComponentName startForegroundService(Intent service) {
                throw new ForegroundServiceStartNotAllowedException("test background refusal");
            }
        };
    }

    @After
    public void tearDown() {
        KeepADBService.resetBackgroundStartHintForTests();
        ShadowToast.reset();
    }

    @Test
    public void trampolineCancelsPendingHintFromSameTap() {
        assertFalse(KeepADBService.start(refusingContext));
        KeepADBService.cancelPendingBackgroundStartHint();

        ShadowLooper.idleMainLooper();

        assertEquals(0, ShadowToast.shownToastCount());
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void unrelatedRefusedStartAfterTrampolineStillShowsHint() {
        // First refusal belongs to the tile tap and is canceled when the trampoline launches.
        assertFalse(KeepADBService.start(refusingContext));
        KeepADBService.cancelPendingBackgroundStartHint();

        // An unrelated refusal (e.g. widget or automation) right afterwards must not be suppressed.
        assertFalse(KeepADBService.start(refusingContext));

        ShadowLooper.idleMainLooper();

        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void refusedStartToastIsRateLimitedAndRecoversAfterCooldown() {
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());

        // Repeated refusal within the cooldown must not spam another toast.
        ShadowLooper.idleMainLooper(KeepADBService.BACKGROUND_HINT_COOLDOWN_MS - 1_000L,
                TimeUnit.MILLISECONDS);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());

        // Once the cooldown has elapsed, a new refusal shows the toast again.
        ShadowLooper.idleMainLooper(2_000L, TimeUnit.MILLISECONDS);
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(2, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void quietStartForFixedPortDoesNotShowToastOrConsumeCooldown() {
        assertFalse(KeepADBService.start(refusingContext, false));
        ShadowLooper.idleMainLooper();
        assertEquals(0, ShadowToast.shownToastCount());

        // A normal refused start right after still shows its hint because cooldown was not spent.
        assertFalse(KeepADBService.start(refusingContext));
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(expectedToastText, ShadowToast.getTextOfLatestToast());
    }
}
