package de.hohnepeople.keepadb;

import android.os.Handler;
import android.os.Message;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.Reflector;

/**
 * #1323: Robolectric drains the main looper while it sets up a test, before the new ActivityThread
 * exists. A message in that window was posted by a thread an earlier test left behind; every
 * context call in it throws and fails the test being set up. So it is dropped.
 */
@Implements(Handler.class)
public class StaleMessageShadowHandler {
    @RealObject private Handler realHandler;

    @Implementation
    protected void dispatchMessage(Message message) {
        if (RuntimeEnvironment.getActivityThread() == null) return;
        Reflector.reflector(RealHandler.class, realHandler).dispatchMessage(message);
    }

    @ForType(Handler.class)
    interface RealHandler {
        @Direct
        void dispatchMessage(Message message);
    }
}
