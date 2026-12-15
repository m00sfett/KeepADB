package de.hohnepeople.keepadb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1186 item 2: {@link KeepADB#wasLastExplicitIntentOff(Context)} copies a persisted "off" into
 * memory. A newer "on" recorded between its read and that copy must not be overwritten with the
 * stale "off".
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBLastDesiredOnLockTest {

    private final Context app = RuntimeEnvironment.getApplication();

    @Before
    public void setUp() {
        KeepADB.resetForTesting(app);
    }

    @After
    public void tearDown() {
        KeepADB.resetForTesting(app);
    }

    @Test
    public void aNewerOnCannotBeOverwrittenByAStaleOffRead() throws Exception {
        KeepADB.recordExplicitIntent(app, false);
        CountDownLatch readerHasReadOff = new CountDownLatch(1);
        CountDownLatch writerDone = new CountDownLatch(1);
        Context pausingReader = pausingOnFirstLastDesiredRead(readerHasReadOff, writerDone);

        Thread reader = new Thread(() -> KeepADB.wasLastExplicitIntentOff(pausingReader));
        reader.start();
        assertTrue(readerHasReadOff.await(5, TimeUnit.SECONDS));

        Thread writer = new Thread(() -> {
            KeepADB.recordExplicitIntent(app, true);
            writerDone.countDown();
        });
        writer.start();
        // With the lock the writer waits for the reader; without it, it finishes first and the
        // reader then copies its stale "off" over the new "on".
        writer.join(500);
        writerDone.countDown();
        reader.join(5_000);
        writer.join(5_000);

        assertTrue(KeepADBPreferences.getLastDesiredOn(app));
        assertFalse("memory must follow the newer on", KeepADB.wasLastExplicitIntentOff());
        assertFalse(KeepADB.wasLastExplicitIntentOff(app));
    }

    /**
     * A context whose preferences pause the first read of the last-desired-on key after it was
     * read, until {@code resume} opens (or a timeout).
     */
    private Context pausingOnFirstLastDesiredRead(CountDownLatch readDone, CountDownLatch resume) {
        SharedPreferences real = app.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
        SharedPreferences pausing = (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(), new Class<?>[] {SharedPreferences.class},
                (proxy, method, args) -> {
                    Object result = method.invoke(real, args);
                    if ("getBoolean".equals(method.getName())
                            && KeepADBPreferences.KEY_LAST_DESIRED_ON.equals(args[0])
                            && readDone.getCount() > 0) {
                        readDone.countDown();
                        resume.await(2, TimeUnit.SECONDS);
                    }
                    return result;
                });
        return new ContextWrapper(app) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return pausing;
            }
        };
    }
}
