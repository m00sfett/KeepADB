package de.hohnepeople.keepadb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowNetworkInfo;

/** #1257: every concurrent Wi-Fi association (STA/STA) counts for the fixed port. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBConcurrentWifiTest {
    private static final int SAE = 4; // WifiInfo.SECURITY_TYPE_SAE, WPA3 personal
    private static final int OPEN = 0; // WifiInfo.SECURITY_TYPE_OPEN
    private static final int UNKNOWN = -1; // WifiInfo.SECURITY_TYPE_UNKNOWN

    private final Context context = ApplicationProvider.getApplicationContext();
    private ConnectivityManager cm;
    private int nextId = 9100;

    @Before
    public void setUp() {
        cm = context.getSystemService(ConnectivityManager.class);
        shadowOf(cm).clearAllNetworks();
    }

    @Test
    public void noOrOneAssociation_leavesTheDecisionToTheSingleConnectionRules() {
        assertFalse(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
        addWifi(OPEN, false);
        assertFalse("one association: the existing rules decide",
                KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void oneAssociationWithoutTransportInfo_doesNotBlock() {
        addWifi(null, false);
        assertFalse(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void twoProtectedAssociations_allow() {
        addWifi(SAE, false);
        addWifi(SAE, false);
        assertFalse(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aSecondOpenAssociation_blocks() {
        addWifi(SAE, false);
        addWifi(OPEN, false);
        assertTrue(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aSecondAssociationOfUnknownSecurity_blocks() {
        addWifi(SAE, false);
        addWifi(UNKNOWN, false);
        assertTrue(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aSecondAssociationWithoutTransportInfo_blocks() {
        addWifi(SAE, false);
        addWifi(null, false);
        assertTrue(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aSecondProtectedAssociationBehindACaptivePortal_blocks() {
        addWifi(SAE, false);
        addWifi(SAE, true);
        assertTrue(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aVpnOverWifi_isNotASecondAssociation() {
        addWifi(SAE, false);
        NetworkCapabilities vpn = ShadowNetworkCapabilities.newInstance();
        shadowOf(vpn).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(vpn).addTransportType(NetworkCapabilities.TRANSPORT_VPN);
        add(vpn);
        assertFalse(KeepADBOpenNetwork.concurrentWifiUnsafe(context));
    }

    @Test
    public void aSecondOpenAssociation_blocksTheFixedPortPolicy() {
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.PROTECTED);
        try {
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
            KeepADBPreferences.setFixedPortConfirmations(context, true, true);
            addWifi(SAE, false);
            assertNull(KeepADBFixedPort.networkBlockReason(context));
            addWifi(OPEN, false);
            assertNotNull(KeepADBFixedPort.networkBlockReason(context));
        } finally {
            KeepADBOpenNetwork.setProbeForTesting(null);
        }
    }

    /** A Wi-Fi network with the given security type, or without transport info for null. */
    private void addWifi(Integer securityType, boolean captivePortal) {
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        if (captivePortal) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL);
        if (securityType != null) shadowOf(caps).setTransportInfo(wifiInfo(securityType));
        add(caps);
    }

    private void add(NetworkCapabilities caps) {
        Network network = ShadowNetwork.newInstance(nextId++);
        NetworkInfo info = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI, 0, true, NetworkInfo.State.CONNECTED);
        shadowOf(cm).addNetwork(network, info);
        shadowOf(cm).setNetworkCapabilities(network, caps);
    }

    static WifiInfo wifiInfo(int securityType) {
        WifiInfo info = new WifiInfo.Builder().build();
        try {
            WifiInfo.class.getMethod("setCurrentSecurityType", int.class).invoke(info, securityType);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return info;
    }
}
