package de.hohnepeople.keepadb.selfpair;

import java.security.GeneralSecurityException;

/**
 * Lifecycle of one persistent ADB key: the fixed TCP port's (#1069) or the one kept for a reset
 * (#1268). Without the user's choice the self-pairing key is neither: it stays in memory only and is
 * discarded after the grant. Tests use a software key; the app uses {@link AndroidAdbKeyStore}.
 */
interface AdbKeyStore {
    /** The stored key, or {@code null} if there is none. */
    AdbIdentity load() throws GeneralSecurityException;

    /** Replaces any stored key with a new one and returns it. */
    AdbIdentity create() throws GeneralSecurityException;

    /** Removes the stored key; does nothing if there is none. */
    void delete() throws GeneralSecurityException;
}
