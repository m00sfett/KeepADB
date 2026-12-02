package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.system.ErrnoException;
import android.system.OsConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;

/**
 * #1069: only a confirmed ECONNREFUSED proves the fixed port closed. Android's IoBridge wraps
 * ENETUNREACH, EACCES and others in a ConnectException as well. Robolectric supplies the real
 * errno constants.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FixedPortProbeTest {
    @Test
    public void jdkRefusalIsRefused() {
        assertEquals(FixedPortClient.Probe.REFUSED, FixedPortClient.classifyConnectFailure(
                new ConnectException("Connection refused")));
    }

    @Test
    public void androidRefusalIsRefused() {
        assertEquals(FixedPortClient.Probe.REFUSED, FixedPortClient.classifyConnectFailure(
                android("ECONNREFUSED (Connection refused)", OsConstants.ECONNREFUSED)));
    }

    @Test
    public void otherErrnoInAConnectExceptionIsUnknown() {
        assertNotEquals(0, OsConstants.ENETUNREACH);
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                android("ENETUNREACH (Network is unreachable)", OsConstants.ENETUNREACH)));
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                android("EACCES (Permission denied)", OsConstants.EACCES)));
        // The errno decides, not the wording.
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                android("Connection refused", OsConstants.EACCES)));
    }

    @Test
    public void timeoutAndOtherErrorsAreUnknown() {
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                new SocketTimeoutException("connect timed out")));
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                new ConnectException("Network is unreachable")));
        assertEquals(FixedPortClient.Probe.UNKNOWN, FixedPortClient.classifyConnectFailure(
                new IOException("Connection refused")));
    }

    /** What IoBridge throws: a ConnectException whose cause is the ErrnoException. */
    private static ConnectException android(String detail, int errno) {
        ConnectException e = new ConnectException(
                "failed to connect to /127.0.0.1 (port 5555): connect failed: " + detail);
        e.initCause(new ErrnoException("connect", errno));
        return e;
    }
}
