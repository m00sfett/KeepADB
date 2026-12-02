package de.hohnepeople.keepadb.keystoretest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.UserManager;

/** #1075 question 5: signs with the persistent key at LOCKED_BOOT_COMPLETED and BOOT_COMPLETED. */
public class BootCheckReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        boolean unlocked = context.getSystemService(UserManager.class).isUserUnlocked();
        String stage = (intent == null ? "?" : intent.getAction()) + " unlocked=" + unlocked;
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                new KeystoreChecks().bootCheck(stage);
            } finally {
                pending.finish();
            }
        }, "keystore-boot-check").start();
    }
}
