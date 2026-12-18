package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * #1225: drives the #1207 queue bound through the real discovery callbacks while a resolve is
 * stalled, and checks the aggregate {@code mdns_resolve_queue} diagnostic on stop and restart.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBEndpointResolveQueueOverflowTest {
    private static final KeepADBEndpoint.Listener IGNORED = new KeepADBEndpoint.Listener() {
        @Override
        public void onEndpoint(String host, int port) {
        }

        @Override
        public void onUnavailable() {
        }
    };

    private static void found(KeepADBFakeNsdProbe probe, String name) {
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceType(KeepADBEndpoint.SERVICE_TYPE);
        info.setServiceName(name);
        probe.discoveryListener.onServiceFound(info);
    }

    private static List<String> queueEvents(Context context) {
        List<String> events = new ArrayList<>();
        for (String line : KeepADBDiagnostics.export(context).split("\n")) {
            if (line.contains("event=mdns_resolve_queue")) events.add(line);
        }
        return events;
    }

    @Test
    public void overflowDuringAStalledResolveIsBoundedCountedAndReportedOncePerSession() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBFakeNsdProbe probe = new KeepADBFakeNsdProbe();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADBEndpoint endpoint = new KeepADBEndpoint(context, probe, scheduler);
        int before = queueEvents(context).size();

        endpoint.discover(IGNORED, false);
        found(probe, "adb-real"); // starts a resolve that never answers
        found(probe, "flood-0");
        found(probe, "flood-0"); // duplicate of a queued name: dropped
        for (int i = 1; i < KeepADBEndpoint.MAX_RESOLVE_QUEUE; i++) found(probe, "flood-" + i);
        found(probe, "flood-extra-1"); // queue full: dropped
        found(probe, "flood-extra-2"); // queue full: dropped

        // Drain: each failed resolve starts the next queued one until the queue is empty.
        List<String> resolved = new ArrayList<>();
        while (true) {
            resolved.add(probe.lastResolveRequest.getServiceName());
            NsdManager.ResolveListener current = probe.resolveListener;
            current.onResolveFailed(probe.lastResolveRequest, NsdManager.FAILURE_INTERNAL_ERROR);
            if (probe.resolveListener == current) break;
        }
        assertEquals("the in-flight resolve plus a full queue, nothing more",
                1 + KeepADBEndpoint.MAX_RESOLVE_QUEUE, resolved.size());
        assertEquals("adb-real", resolved.get(0));
        assertEquals("flood-0", resolved.get(1));
        assertEquals("flood-" + (KeepADBEndpoint.MAX_RESOLVE_QUEUE - 1),
                resolved.get(resolved.size() - 1));
        assertFalse(resolved.contains("flood-extra-1"));
        assertFalse(resolved.contains("flood-extra-2"));
        assertEquals("nothing is logged before stop", before, queueEvents(context).size());

        endpoint.stop();
        List<String> events = queueEvents(context);
        assertEquals("one aggregate diagnostic on stop: " + events, before + 1, events.size());
        String event = events.get(events.size() - 1);
        assertTrue(event, event.contains("outcome=dropped") && event.endsWith("detail=count=3"));

        endpoint.stop();
        assertEquals("a second stop reports nothing new", before + 1, queueEvents(context).size());

        // Restart: the counter starts from zero again.
        endpoint.discover(IGNORED, false);
        found(probe, "adb-real"); // stalls again
        found(probe, "flood-0");
        found(probe, "flood-0"); // dropped
        endpoint.stop();
        events = queueEvents(context);
        assertEquals("one diagnostic per session: " + events, before + 2, events.size());
        event = events.get(events.size() - 1);
        assertTrue(event, event.endsWith("detail=count=1"));
    }
}
