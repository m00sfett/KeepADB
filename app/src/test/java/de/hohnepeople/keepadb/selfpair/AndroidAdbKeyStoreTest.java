package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;

/**
 * #1069: the Keystore key parameters as verified on a device in #1075. Robolectric has no
 * AndroidKeyStore, so generating, loading and deleting the key stay a device check.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AndroidAdbKeyStoreTest {
    @Test
    public void keySpecCoversAllThreeSignatures() {
        KeyGenParameterSpec spec = AndroidAdbKeyStore.keySpec(AndroidAdbKeyStore.FIXED_PORT);
        // Renaming an alias would orphan the keys of installed versions.
        assertEquals("keepadb-fixed-port", spec.getKeystoreAlias());
        assertEquals("keepadb-selfpair",
                AndroidAdbKeyStore.keySpec(AndroidAdbKeyStore.RESET).getKeystoreAlias());
        assertEquals(2048, spec.getKeySize());
        assertTrue((spec.getPurposes() & KeyProperties.PURPOSE_SIGN) != 0);
        assertEquals(0, spec.getPurposes()
                & (KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT));
        // NONE: A_AUTH (DigestInfo is prepended by hand); SHA-256: TLS PSS and the certificate.
        assertArrayEquals(new String[] {KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256},
                sorted(spec.getDigests()));
        assertArrayEquals(new String[] {KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                KeyProperties.SIGNATURE_PADDING_RSA_PSS}, sorted(spec.getSignaturePaddings()));
        assertFalse(spec.isUserAuthenticationRequired());
    }

    private static String[] sorted(String[] values) {
        String[] copy = values.clone();
        Arrays.sort(copy);
        return copy;
    }
}
