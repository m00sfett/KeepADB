package de.hohnepeople.keepadb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * #998: the exported entry point of the automation interface, one of the app's three exported
 * receivers (the Tasker/Locale plugin has the other two). Any installed app can send to it, so it
 * decides nothing itself: {@link KeepADBAutomation} checks the opt-in, the token and the network
 * protection. The app's other receivers stay non-exported.
 */
public class KeepADBAutomationReceiver extends BroadcastReceiver {
    private static final String TAG = "KeepADBAutomation";

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            KeepADBAutomation.handle(context, intent);
        } catch (RuntimeException e) {
            // A foreign sender can attach extras that fail to unparcel; that must never crash
            // the app. The message is not logged: it could echo the sender's extras.
            Log.w(TAG, "Automation request failed: " + e.getClass().getSimpleName());
        }
    }
}
