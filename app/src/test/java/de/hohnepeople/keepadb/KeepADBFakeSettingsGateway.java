package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory {@link KeepADBSettingsGateway} fake with a write log, so a test can assert the
 * final applied on/off state and the exact sequence of writes without a real ContentResolver
 * (#249).
 */
final class KeepADBFakeSettingsGateway implements KeepADBSettingsGateway {
    private boolean enabled;
    private boolean writeSuccess = true;
    private boolean writeThrowsSecurityException;
    private boolean writeTakesEffect = true;
    private boolean unreadable;
    final List<Boolean> writes = new ArrayList<>();

    KeepADBFakeSettingsGateway(boolean initiallyEnabled) {
        this.enabled = initiallyEnabled;
    }

    /** The user switched Wifi-ADB in Android's own settings: no write by the app is logged. */
    void setEnabledByUser(boolean on) {
        this.enabled = on;
    }

    void setWriteSuccess(boolean writeSuccess) {
        this.writeSuccess = writeSuccess;
    }

    /** Makes every write fail like a platform that revoked the grant behind the app's back. */
    void setWriteThrowsSecurityException(boolean writeThrowsSecurityException) {
        this.writeThrowsSecurityException = writeThrowsSecurityException;
    }

    /** #1457: false accepts every write but leaves the value as it is. */
    void setWriteTakesEffect(boolean writeTakesEffect) {
        this.writeTakesEffect = writeTakesEffect;
    }

    /** Makes every read fail like an OEM read restriction (#580). */
    void setUnreadable(boolean unreadable) {
        this.unreadable = unreadable;
    }

    @Override
    public boolean isEnabled(Context context) {
        if (unreadable) throw new SecurityException("adb_wifi_enabled is not readable");
        return enabled;
    }

    @Override
    public boolean write(Context appContext, boolean on) {
        writes.add(on);
        if (writeThrowsSecurityException) {
            throw new SecurityException("WRITE_SECURE_SETTINGS refused by the platform");
        }
        if (!writeSuccess) {
            return false;
        }
        if (writeTakesEffect) enabled = on;
        return true;
    }
}
