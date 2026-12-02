package de.hohnepeople.keepadb.selfpair;

import java.security.GeneralSecurityException;

/**
 * Lifecycle of the one persistent ADB key that the fixed TCP port uses (#1069). It is separate
 * from the self-pairing key, which stays in memory only and is discarded after the grant. Tests
 * use a software key; the app uses {@link AndroidFixedPortKeyStore}.
 */
interface FixedPortKeyStore {
    /** The stored key, or {@code null} if there is none. */
    AdbIdentity load() throws GeneralSecurityException;

    /** Replaces any stored key with a new one and returns it. */
    AdbIdentity create() throws GeneralSecurityException;

    /** Removes the stored key; does nothing if there is none. */
    void delete() throws GeneralSecurityException;
}
