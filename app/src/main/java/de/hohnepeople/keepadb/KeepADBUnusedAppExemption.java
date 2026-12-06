package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/**
 * #1134: Android's switch that removes the permissions of an app it counts as unused ("Remove
 * permissions if app is unused", from Android 12 "Pause app activity if unused"). Measured on
 * emulators: on Android 11 use only through the tile, a widget or automation counts as unused, so
 * location goes after a few months and the network protection fails closed. KeepADB only reads the
 * state and opens Android's screen; the user decides.
 */
final class KeepADBUnusedAppExemption {
    private KeepADBUnusedAppExemption() {
    }

    /** Whether Android keeps KeepADB's permissions however long it goes unused. */
    static boolean isExempt(Context context) {
        try {
            return context.getPackageManager().isAutoRevokeWhitelisted();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Android's screen with the switch, else the app details where it sits on most devices. */
    static void openSettings(Activity activity) {
        Uri app = Uri.fromParts("package", activity.getPackageName(), null);
        try {
            activity.startActivity(new Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, app));
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                activity.startActivity(
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Some customized devices expose neither screen.
            }
        }
    }
}
