package de.hohnepeople.keepadb;

import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import de.hohnepeople.keepadb.endpoint.discovery.KeepADBNsdProbe;

/**
 * Records what {@link KeepADBEndpoint} asks of mDNS discovery, so a test can assert call counts
 * and drive {@code stop()} without a real {@code NsdManager} or a real mDNS responder (#249).
 *
 * <p>Tests drive the captured callbacks. Use Robolectric for populated service records.
 */
final class KeepADBFakeNsdProbe implements KeepADBNsdProbe {
    NsdManager.DiscoveryListener discoveryListener;
    NsdManager.ResolveListener resolveListener;
    NsdServiceInfo lastResolveRequest;
    int resolveServiceCallCount;
    int discoverServicesCallCount;
    int stopServiceDiscoveryCallCount;

    @Override
    public void discoverServices(String serviceType, NsdManager.DiscoveryListener listener) {
        discoveryListener = listener;
        discoverServicesCallCount++;
    }

    @Override
    public void resolveService(NsdServiceInfo serviceInfo, NsdManager.ResolveListener listener) {
        resolveServiceCallCount++;
        lastResolveRequest = serviceInfo;
        resolveListener = listener;
    }

    @Override
    public void stopServiceDiscovery(NsdManager.DiscoveryListener listener) {
        stopServiceDiscoveryCallCount++;
    }
}
