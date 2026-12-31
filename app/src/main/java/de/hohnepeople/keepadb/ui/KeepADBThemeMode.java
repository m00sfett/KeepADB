package de.hohnepeople.keepadb.ui;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;

/** #1464: the look of the app: Android's own setting, always light or always dark. */
public enum KeepADBThemeMode {
    SYSTEM("system", UiModeManager.MODE_NIGHT_AUTO, Configuration.UI_MODE_NIGHT_UNDEFINED),
    LIGHT("light", UiModeManager.MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_NO),
    DARK("dark", UiModeManager.MODE_NIGHT_YES, Configuration.UI_MODE_NIGHT_YES);

    /** The value in the preferences; never rename one. */
    public final String stored;
    /**
     * For {@code UiModeManager#setApplicationNightMode} (API 31). AUTO there removes the app's own
     * choice, so the app follows Android again.
     */
    public final int applicationNightMode;
    private final int nightBits;

    KeepADBThemeMode(String stored, int applicationNightMode, int nightBits) {
        this.stored = stored;
        this.applicationNightMode = applicationNightMode;
        this.nightBits = nightBits;
    }

    /** The mode stored as {@code value}; anything unknown follows Android. */
    public static KeepADBThemeMode fromStored(String value) {
        for (KeepADBThemeMode mode : values()) {
            if (mode.stored.equals(value)) return mode;
        }
        return SYSTEM;
    }

    /** {@code base} with the resources of this look; {@code base} itself when Android decides. */
    public Context wrap(Context base) {
        if (this == SYSTEM) return base;
        Configuration override = new Configuration();
        override.fontScale = 0; // undefined: keep the user's font size instead of resetting it to 1
        override.uiMode = nightBits;
        return base.createConfigurationContext(override);
    }

    /** Whether {@code screen} already shows this look. */
    public boolean isAppliedTo(Context screen) {
        int wanted = this == SYSTEM ? nightBits(screen.getApplicationContext()) : nightBits;
        return nightBits(screen) == wanted;
    }

    private static int nightBits(Context context) {
        return context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }
}
