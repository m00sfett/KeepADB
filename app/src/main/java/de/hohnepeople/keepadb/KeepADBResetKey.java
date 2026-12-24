package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.security.GeneralSecurityException;

/**
 * #1268: whether the self-pairing key was kept for "Reset App". The key itself is only in the
 * Android Keystore; the preference holds its public fingerprint, so screens and warnings need no
 * Keystore access on the main thread. {@link #sync} makes the preference follow the Keystore.
 */
final class KeepADBResetKey {
    /** The Keystore side; a seam for tests (Robolectric has no AndroidKeyStore). */
    interface Store {
        String fingerprint() throws GeneralSecurityException;

        void delete() throws GeneralSecurityException;
    }

    private static final String TAG = "KeepADBResetKey";
    private static final String KEY_FINGERPRINT = "reset_key_fingerprint";
    private static final Store REAL = new Store() {
        @Override
        public String fingerprint() throws GeneralSecurityException {
            return SelfPairSession.keptKeyFingerprint();
        }

        @Override
        public void delete() throws GeneralSecurityException {
            SelfPairSession.deleteKeptKey();
        }
    };
    private static volatile Store store = REAL;

    private KeepADBResetKey() {}

    /** The fingerprint as Android lists it under paired devices, {@code null} if not known. */
    static String fingerprint(Context context) {
        String value = prefs(context).getString(KEY_FINGERPRINT, "");
        return value.isEmpty() ? null : value;
    }

    /** Also while a key may be there that could not be checked: then it can still be deleted. */
    static boolean isStored(Context context) {
        return prefs(context).contains(KEY_FINGERPRINT);
    }

    /**
     * Before an attempt that may keep a key: leaves a mark on disk, so a process death in between
     * cannot leave a key behind that nobody knows about; see {@link #syncAtStart}. Without the
     * mark ({@code false}) no key may be kept.
     */
    static boolean expect(Context context) {
        return prefs(context).edit().putString(KEY_FINGERPRINT, "").commit();
    }

    /** Reads the Keystore; call it off the main thread. Unreadable: the preference stays. */
    static void sync(Context context) {
        try {
            String current = store.fingerprint();
            SharedPreferences.Editor editor = prefs(context).edit();
            if (current == null) {
                editor.remove(KEY_FINGERPRINT);
            } else {
                editor.putString(KEY_FINGERPRINT, current);
            }
            editor.apply();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot read the kept key", e);
        }
    }

    /**
     * Once per process, in the background; does nothing if no key was ever kept. A mark without a
     * fingerprint is an attempt that never reported a grant: its key is deleted, not taken over.
     */
    static void syncAtStart(Context context) {
        Context app = context.getApplicationContext();
        if (!isStored(app)) return;
        boolean confirmed = fingerprint(app) != null;
        new Thread(() -> {
            if (confirmed) {
                sync(app);
            } else {
                delete(app);
            }
        }, "keepadb-reset-key").start();
    }

    /**
     * Deletes the key, then forgets its fingerprint; returns whether it is gone. Call it off the
     * main thread.
     */
    static boolean delete(Context context) {
        try {
            store.delete();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot delete the kept key", e);
            return false;
        }
        prefs(context).edit().remove(KEY_FINGERPRINT).apply();
        return true;
    }

    /** Tests: a fake Keystore; {@code null} restores the real one. */
    static void setStoreForTesting(Store next) {
        store = next == null ? REAL : next;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }
}
