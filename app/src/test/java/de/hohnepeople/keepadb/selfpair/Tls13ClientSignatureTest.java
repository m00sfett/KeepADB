package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.SignatureException;
import java.security.SignatureSpi;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.util.Arrays;

/**
 * #1069: the TLS 1.3 client CertificateVerify for a software key and for a Keystore key. The
 * Keystore throws on {@code setParameter} and signs PSS with salt 32 by default (device result of
 * #1075); a provider that behaves the same stands in for it here.
 */
public class Tls13ClientSignatureTest {
    private static final PSSParameterSpec TLS_PSS =
            new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1);
    private static KeyPair pair;

    /** Signs like the Android Keystore: PSS salt 32, and setParameter is unsupported. */
    public static final class KeystoreLikePss extends SignatureSpi {
        private Signature delegate;

        @Override
        protected void engineInitSign(PrivateKey key) throws InvalidKeyException {
            try {
                delegate = Signature.getInstance("RSASSA-PSS", "SunRsaSign");
                delegate.setParameter(TLS_PSS);
            } catch (GeneralSecurityException e) {
                throw new InvalidKeyException(e);
            }
            delegate.initSign(key);
        }

        @Override
        protected void engineInitVerify(PublicKey key) throws InvalidKeyException {
            throw new InvalidKeyException("sign only");
        }

        @Override
        protected void engineUpdate(byte b) throws SignatureException {
            delegate.update(b);
        }

        @Override
        protected void engineUpdate(byte[] data, int offset, int length)
                throws SignatureException {
            delegate.update(data, offset, length);
        }

        @Override
        protected byte[] engineSign() throws SignatureException {
            return delegate.sign();
        }

        @Override
        protected boolean engineVerify(byte[] signature) throws SignatureException {
            throw new SignatureException("sign only");
        }

        @Override
        protected void engineSetParameter(AlgorithmParameterSpec params) {
            throw new UnsupportedOperationException("Keystore keys take no PSS parameters");
        }

        @Override
        @Deprecated
        protected void engineSetParameter(String param, Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
        @Deprecated
        protected Object engineGetParameter(String param) {
            throw new UnsupportedOperationException();
        }
    }

    @BeforeClass
    public static void createKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        pair = generator.generateKeyPair();
    }

    @Test
    public void softwareKeySignsWithExplicitPssParameters() throws Exception {
        AdbIdentity identity = AdbIdentity.fromKeyPair(pair, false);
        assertFalse(identity.keystoreBacked);
        assertVerifies(identity);
    }

    @Test
    @SuppressWarnings("deprecation") // android.jar only has Provider(String, double, String)
    public void keystoreKeySignsWithoutSetParameter() throws Exception {
        AdbIdentity identity = AdbIdentity.fromKeyPair(pair, true);
        Provider keystore = new Provider("KeystoreLikePss", 1.0, "test stand-in") {
            {
                put("Signature.SHA256withRSA/PSS", KeystoreLikePss.class.getName());
            }
        };
        Security.insertProviderAt(keystore, 1);
        try {
            assertVerifies(identity);
        } finally {
            Security.removeProvider(keystore.getName());
        }
    }

    @Test
    public void ephemeralSelfPairKeyIsNotKeystoreBacked() throws Exception {
        assertFalse(AdbIdentity.create().keystoreBacked);
    }

    private static void assertVerifies(AdbIdentity identity) throws Exception {
        byte[] transcriptHash = new byte[32];
        new SecureRandom().nextBytes(transcriptHash);
        ByteBuffer message = ByteBuffer.wrap(
                Tls13Channel.clientCertificateVerify(identity, transcriptHash));
        assertEquals(15, message.get());
        int length = ((message.get() & 0xff) << 16) | ((message.get() & 0xff) << 8)
                | (message.get() & 0xff);
        assertEquals(message.remaining(), length);
        assertEquals(0x0804, message.getShort() & 0xffff);
        byte[] signature = new byte[message.getShort() & 0xffff];
        message.get(signature);

        byte[] padding = new byte[64];
        Arrays.fill(padding, (byte) 0x20);
        Signature verifier = Signature.getInstance("RSASSA-PSS", "SunRsaSign");
        verifier.setParameter(TLS_PSS);
        verifier.initVerify(identity.publicKey);
        verifier.update(padding);
        verifier.update("TLS 1.3, client CertificateVerify".getBytes(StandardCharsets.US_ASCII));
        verifier.update((byte) 0);
        verifier.update(transcriptHash);
        assertTrue(verifier.verify(signature));
    }
}
