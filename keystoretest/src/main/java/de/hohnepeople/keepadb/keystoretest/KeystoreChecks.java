package de.hohnepeople.keepadb.keystoretest;

import android.os.Build;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import android.util.Log;

import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.util.Arrays;

import javax.crypto.Cipher;

/**
 * #1075: answers the Keystore questions for the fixed-port key of #1069. Every line goes to
 * logcat with tag {@link #TAG} as {@code Qn PASS|FAIL|INFO ...}. No key material is logged.
 *
 * <p>Kept as the original spike, not as a reference implementation. Two facts from the device run
 * on the P60 (recorded in #1075) are NOT what this code does: {@code setParameter(PSSParameterSpec)}
 * throws UnsupportedOperationException on a Keystore key, and signing without it yields PSS with
 * salt 32; the Keystore's own certificate is PSS-signed there, so #1069 must build and sign its own
 * client certificate (TBS from AdbIdentity, SHA256withRSA). The PSS and certificate checks below
 * only show that the provider signs; follow #1075, not this code, for those two paths.
 */
final class KeystoreChecks {
    static final String TAG = "KSTEST";
    static final String PERSIST_ALIAS = "keepadb-fixedport-persist";
    private static final String TEMP_ALIAS = "keepadb-fixedport-temp";
    private static final String KEYSTORE = "AndroidKeyStore";
    /** DER prefix of DigestInfo for SHA-1 (RFC 8017, 9.2 note 1). */
    private static final byte[] SHA1_DIGEST_INFO = {
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};
    private static final PSSParameterSpec ADB_PSS =
            new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1);

    private final StringBuilder report = new StringBuilder();

    String report() {
        return report.toString();
    }

    /** Questions 1-4 and 6 (and the "existed before" half of the uninstall check). */
    void runAll() {
        log("INFO", "Q0", "sdk=" + Build.VERSION.SDK_INT + " device=" + Build.MODEL);
        try {
            KeyStore ks = keyStore();
            log("INFO", "Q6", "persistent alias existed at start=" + ks.containsAlias(PERSIST_ALIAS));
            if (!ks.containsAlias(PERSIST_ALIAS)) generate(PERSIST_ALIAS, "Q1");
            describe(ks, PERSIST_ALIAS);
            signChecks(ks, PERSIST_ALIAS, "run");
            certificateCheck(ks);
            deleteCheck(ks);
        } catch (Throwable t) {
            log("FAIL", "Q*", t.toString());
        }
    }

    /** Question 5: called from the boot receiver; only uses an existing key. */
    void bootCheck(String stage) {
        try {
            KeyStore ks = keyStore();
            if (!ks.containsAlias(PERSIST_ALIAS)) {
                log("FAIL", "Q5", stage + " persistent key missing");
                return;
            }
            signChecks(ks, PERSIST_ALIAS, stage);
        } catch (Throwable t) {
            log("FAIL", "Q5", stage + " " + t);
        }
    }

    private void generate(String alias, String question) throws Exception {
        long start = SystemClock.elapsedRealtime();
        KeyPairGenerator generator =
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE);
        generator.initialize(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                        KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setUserAuthenticationRequired(false)
                .setIsStrongBoxBacked(false)
                .build());
        generator.generateKeyPair();
        log("PASS", question, "generated RSA-2048 {NONE,SHA256}x{PKCS1,PSS} in "
                + (SystemClock.elapsedRealtime() - start) + " ms");
    }

    private void describe(KeyStore ks, String alias) throws Exception {
        PrivateKey key = (PrivateKey) ks.getKey(alias, null);
        KeyInfo info = KeyFactory.getInstance(key.getAlgorithm(), KEYSTORE)
                .getKeySpec(key, KeyInfo.class);
        String level = Build.VERSION.SDK_INT >= 31
                ? "securityLevel=" + info.getSecurityLevel()
                : "insideSecureHardware=" + info.isInsideSecureHardware();
        log("INFO", "Q1", level + " size=" + info.getKeySize());
    }

    private void signChecks(KeyStore ks, String alias, String stage) throws Exception {
        PrivateKey key = (PrivateKey) ks.getKey(alias, null);
        PublicKey pub = ks.getCertificate(alias).getPublicKey();
        byte[] data = random(64);

        // Question 2: TLS 1.3 CertificateVerify, RSA-PSS SHA-256, salt 32.
        try {
            long start = SystemClock.elapsedRealtime();
            Signature s = Signature.getInstance("SHA256withRSA/PSS");
            s.initSign(key);
            boolean paramsSet;
            try {
                s.setParameter(ADB_PSS);
                paramsSet = true;
            } catch (Exception e) {
                paramsSet = false;
                log("INFO", "Q2", stage + " setParameter rejected: " + e);
            }
            s.update(data);
            byte[] sig = s.sign();
            long ms = SystemClock.elapsedRealtime() - start;
            Signature v = Signature.getInstance("SHA256withRSA/PSS");
            v.initVerify(pub);
            v.setParameter(ADB_PSS);
            v.update(data);
            boolean ok = v.verify(sig);
            log(ok ? "PASS" : "FAIL", "Q2", stage + " PSS salt32 verifies=" + ok
                    + " explicitParams=" + paramsSet + " " + ms + " ms");
        } catch (Exception e) {
            log("FAIL", "Q2", stage + " " + e);
        }

        // Question 3: classic A_AUTH, RSA_sign(NID_sha1, token) = PKCS#1 v1.5 over DigestInfo || token.
        try {
            byte[] token = random(20);
            byte[] input = concat(SHA1_DIGEST_INFO, token);
            long start = SystemClock.elapsedRealtime();
            Signature s = Signature.getInstance("NONEwithRSA");
            s.initSign(key);
            s.update(input);
            byte[] sig = s.sign();
            long ms = SystemClock.elapsedRealtime() - start;
            // Recover the encoded message with the public key: it must be exactly
            // 00 01 FF..FF 00 DigestInfo(SHA-1) token, which is what adbd's RSA_verify checks.
            Cipher raw = Cipher.getInstance("RSA/ECB/NoPadding");
            raw.init(Cipher.DECRYPT_MODE, pub);
            byte[] em = raw.doFinal(sig);
            boolean ok = isPkcs1Type1(em, input);
            log(ok ? "PASS" : "FAIL", "Q3", stage + " NONEwithRSA equals RSA_sign(NID_sha1)="
                    + ok + " sigLen=" + sig.length + " " + ms + " ms");
        } catch (Exception e) {
            log("FAIL", "Q3", stage + " " + e);
        }
    }

    /** Question 4: the Keystore's own self-signed certificate and SHA256withRSA (PKCS#1) signing. */
    private void certificateCheck(KeyStore ks) {
        try {
            X509Certificate cert = (X509Certificate) ks.getCertificate(PERSIST_ALIAS);
            cert.verify(cert.getPublicKey());
            log("PASS", "Q4", "Keystore certificate self-verifies, sigAlg=" + cert.getSigAlgName()
                    + " notAfter=" + cert.getNotAfter());
            PrivateKey key = (PrivateKey) ks.getKey(PERSIST_ALIAS, null);
            byte[] tbs = random(300);
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(key);
            s.update(tbs);
            byte[] sig = s.sign();
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(cert.getPublicKey());
            v.update(tbs);
            boolean ok = v.verify(sig);
            log(ok ? "PASS" : "FAIL", "Q4", "SHA256withRSA over a TBS blob verifies=" + ok);
        } catch (Exception e) {
            log("FAIL", "Q4", e.toString());
        }
    }

    /** Question 6: deleteEntry removes the key. */
    private void deleteCheck(KeyStore ks) {
        try {
            generate(TEMP_ALIAS, "Q6");
            ks.deleteEntry(TEMP_ALIAS);
            boolean gone = !keyStore().containsAlias(TEMP_ALIAS);
            log(gone ? "PASS" : "FAIL", "Q6", "deleteEntry removes the alias=" + gone);
        } catch (Exception e) {
            log("FAIL", "Q6", e.toString());
        }
    }

    static boolean isPkcs1Type1(byte[] em, byte[] payload) {
        int n = em.length;
        int ps = n - 3 - payload.length;
        if (ps < 8 || em[0] != 0x00 || em[1] != 0x01) return false;
        for (int i = 2; i < 2 + ps; i++) if (em[i] != (byte) 0xFF) return false;
        if (em[2 + ps] != 0x00) return false;
        return Arrays.equals(Arrays.copyOfRange(em, 3 + ps, n), payload);
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        return ks;
    }

    private static byte[] random(int size) {
        byte[] out = new byte[size];
        new SecureRandom().nextBytes(out);
        return out;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private void log(String outcome, String question, String detail) {
        String line = question + " " + outcome + " " + detail;
        Log.i(TAG, line);
        report.append(line).append('\n');
    }
}
