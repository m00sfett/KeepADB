package de.hohnepeople.keepadb.endpoint.discovery;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.wifi.WifiManager;

/** Creates discovery adapters from the application context. Missing services yield null. */
public final class DiscoveryAdapters {
    private DiscoveryAdapters() {}

    public static KeepADBNsdProbe nsdProbe(Context appContext) {
        NsdManager manager = (NsdManager) appContext.getSystemService(Context.NSD_SERVICE);
        return manager == null ? null : new KeepADBAndroidNsdProbe(manager);
    }

    public static KeepADBMulticastLock multicastLock(Context appContext) {
        WifiManager manager = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
        if (manager == null) {
            return null;
        }
        WifiManager.MulticastLock lock =
                manager.createMulticastLock("de.hohnepeople.keepadb.KeepADBEndpoint");
        lock.setReferenceCounted(false);
        return new KeepADBAndroidMulticastLock(lock);
    }
}
