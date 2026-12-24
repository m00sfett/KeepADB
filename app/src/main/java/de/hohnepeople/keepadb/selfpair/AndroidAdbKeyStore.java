package de.hohnepeople.keepadb.selfpair;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;

/**
 * A persistent ADB key in the Android Keystore (#1069): RSA-2048, non-exportable. Each purpose has
 * its own fixed alias, so deleting or replacing one key never affects the other. A key never touches SharedPreferences or files, so neither Android's backup and device
 * transfer nor KeepADB's settings export can carry it, and it is gone after an uninstall.
 *
 * <p>The parameters are the ones verified on a device in #1075: PKCS#1 v1.5 with no digest for the
 * classic ADB {@code A_AUTH} signature, PSS with SHA-256 for the TLS 1.3 CertificateVerify, and
 * PKCS#1 v1.5 with SHA-256 for the self-signed certificate.
 *
 * <p>Robolectric has no AndroidKeyStore: create, load and delete are verified on a device, not in
 * unit tests, which only pin {@link #keySpec}.
 */
final class AndroidAdbKeyStore implements AdbKeyStore {
    /** The fixed-port key (#1069). */
    static final String FIXED_PORT = "keepadb-fixed-port";
    /** The self-pairing key a user chose to keep for a later reset (#1268). */
    static final String RESET = "keepadb-selfpair";
    private static final String PROVIDER = "AndroidKeyStore";

    private final String alias;

    AndroidAdbKeyStore(String alias) {
        this.alias = alias;
    }

    @Override
    public AdbIdentity load() throws GeneralSecurityException {
        KeyStore store = keyStore();
        if (!store.containsAlias(alias)) {
            return null;
        }
        PrivateKey key = (PrivateKey) store.getKey(alias, null);
        Certificate certificate = store.getCertificate(alias);
        if (key == null || certificate == null) {
            // The alias exists: "no key" would be wrong (#1089 re-checks only on a confirmed absence).
            throw new GeneralSecurityException("key exists but cannot be read");
        }
        // Only the public key is taken from the Keystore's certificate; the TLS certificate is
        // built by AdbIdentity.
        return AdbIdentity.fromKeyPair(new KeyPair(certificate.getPublicKey(), key), true);
    }

    @Override
    public AdbIdentity create() throws GeneralSecurityException {
        delete();
        KeyPairGenerator generator =
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, PROVIDER);
        generator.initialize(keySpec(alias));
        generator.generateKeyPair();
        AdbIdentity identity = load();
        if (identity == null) {
            throw new GeneralSecurityException("generated key is not in the Keystore");
        }
        return identity;
    }

    /**
     * NONE digest with PKCS#1 padding for {@code A_AUTH}, SHA-256 with PSS for the TLS
     * CertificateVerify and SHA-256 with PKCS#1 for the certificate.
     */
    static KeyGenParameterSpec keySpec(String alias) {
        return new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                        KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setUserAuthenticationRequired(false)
                .build();
    }

    @Override
    public void delete() throws GeneralSecurityException {
        KeyStore store = keyStore();
        if (store.containsAlias(alias)) {
            store.deleteEntry(alias);
        }
    }

    private static KeyStore keyStore() throws GeneralSecurityException {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        try {
            store.load(null);
        } catch (IOException e) {
            throw new GeneralSecurityException("cannot open the Android Keystore", e);
        }
        return store;
    }
}
