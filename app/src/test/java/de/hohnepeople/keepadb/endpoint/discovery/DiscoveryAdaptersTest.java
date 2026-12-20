package de.hohnepeople.keepadb.endpoint.discovery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DiscoveryAdaptersTest {
    @Test
    public void missingServicesLeaveBothAdaptersAbsent() {
        Context unavailable = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override
            public Object getSystemService(String name) {
                return null;
            }
        };
        assertNull(DiscoveryAdapters.nsdProbe(unavailable));
        assertNull(DiscoveryAdapters.multicastLock(unavailable));
    }

    @Test
    public void availableServicesProvideAProbeAndANonReferenceCountedLock() {
        Context app = RuntimeEnvironment.getApplication();
        assertNotNull(DiscoveryAdapters.nsdProbe(app));
        KeepADBMulticastLock lock = DiscoveryAdapters.multicastLock(app);
        assertNotNull(lock);
        assertFalse(lock.isHeld());
        lock.acquire();
        try {
            lock.acquire();
            assertTrue(lock.isHeld());
        } finally {
            lock.release();
        }
        assertFalse(lock.isHeld());
    }
}
