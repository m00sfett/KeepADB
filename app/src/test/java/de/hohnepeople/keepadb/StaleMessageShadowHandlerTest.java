package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** #1323: a leftover message must not run while Robolectric still sets up the next test. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StaleMessageShadowHandlerTest {
    @Test
    public void onlyAMessageWithoutAnActivityThreadIsDropped() {
        AtomicInteger ran = new AtomicInteger();
        Handler main = new Handler(Looper.getMainLooper());
        Object activityThread = RuntimeEnvironment.getActivityThread();

        RuntimeEnvironment.setActivityThread(null);
        try {
            main.post(ran::incrementAndGet);
            shadowOf(Looper.getMainLooper()).idle();
        } finally {
            RuntimeEnvironment.setActivityThread(activityThread);
        }
        assertEquals("dropped during the setup", 0, ran.get());

        main.post(ran::incrementAndGet);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("runs normally afterwards", 1, ran.get());
    }
}
