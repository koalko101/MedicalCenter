package com.medical.sensitive_data_repository.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Security;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KEM;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.jcajce.spec.MLKEMParameterSpec;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class PqEncryptionService {
    private static final String PROVIDER = "BC";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final SecureRandom random = new SecureRandom();

    public PqEncryptionService() {
        if (Security.getProvider(PROVIDER) == null) Security.addProvider(new BouncyCastleProvider());
    }

    public KeyMaterial generateCardKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("ML-KEM", PROVIDER);
            generator.initialize(MLKEMParameterSpec.ml_kem_768, random);
            KeyPair pair = generator.generateKeyPair();
            return new KeyMaterial(pair.getPublic().getEncoded(), pair.getPrivate().getEncoded());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("ML-KEM-768 is not available", exception);
        }
    }

    public EncryptedPayload encrypt(byte[] publicKeyBytes, byte[] plaintext, UUID patientId,
            UUID resourceId, int version) {
        try {
            EncryptionContext context = newEncryptor(publicKeyBytes, patientId, resourceId, version);
            byte[] ciphertext = context.cipher().doFinal(plaintext);
            return new EncryptedPayload(context.encapsulation(), context.nonce(), ciphertext);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt medical data with ML-KEM-768/AES-256-GCM", exception);
        }
    }

    public EncryptionContext newEncryptor(byte[] publicKeyBytes, UUID patientId, UUID resourceId, int version) {
        try {
            var publicKey = KeyFactory.getInstance("ML-KEM", PROVIDER)
                    .generatePublic(new X509EncodedKeySpec(publicKeyBytes));
            KEM kem = KEM.getInstance("ML-KEM", PROVIDER);
            KEM.Encapsulated encapsulated = kem.newEncapsulator(publicKey).encapsulate();
            SecretKey sharedSecret = encapsulated.key();
            byte[] aesKey = sharedSecret.getEncoded();
            if (aesKey == null || aesKey.length != 32) {
                throw new IllegalStateException("ML-KEM provider did not return a 256-bit key");
            }
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            aes.updateAAD(aad(patientId, resourceId, version));
            java.util.Arrays.fill(aesKey, (byte) 0);
            return new EncryptionContext(encapsulated.encapsulation(), nonce, aes);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt medical data with ML-KEM-768/AES-256-GCM", exception);
        }
    }

    public byte[] decrypt(byte[] privateKeyBytes, EncryptedPayload payload, UUID patientId,
            UUID resourceId, int version) {
        byte[] aesKey = null;
        try {
            var privateKey = KeyFactory.getInstance("ML-KEM", PROVIDER)
                    .generatePrivate(new PKCS8EncodedKeySpec(privateKeyBytes));
            KEM kem = KEM.getInstance("ML-KEM", PROVIDER);
            SecretKey sharedSecret = kem.newDecapsulator(privateKey)
                    .decapsulate(payload.encapsulation());
            aesKey = sharedSecret.getEncoded();
            if (aesKey == null || aesKey.length != 32) {
                throw new IllegalStateException("ML-KEM provider did not return a 256-bit key");
            }
            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(TAG_BITS, payload.nonce()));
            aes.updateAAD(aad(patientId, resourceId, version));
            return aes.doFinal(payload.ciphertext());
        } catch (GeneralSecurityException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Medical data could not be decrypted or failed integrity verification");
        } finally {
            if (aesKey != null) java.util.Arrays.fill(aesKey, (byte) 0);
        }
    }

    public Cipher newDecryptor(byte[] privateKeyBytes, EncryptedPayload payload, UUID patientId,
            UUID resourceId, int version) {
        byte[] aesKey = null;
        try {
            var privateKey = KeyFactory.getInstance("ML-KEM", PROVIDER)
                    .generatePrivate(new PKCS8EncodedKeySpec(privateKeyBytes));
            KEM kem = KEM.getInstance("ML-KEM", PROVIDER);
            SecretKey sharedSecret = kem.newDecapsulator(privateKey).decapsulate(payload.encapsulation());
            aesKey = sharedSecret.getEncoded();
            if (aesKey == null || aesKey.length != 32) {
                throw new IllegalStateException("ML-KEM provider did not return a 256-bit key");
            }
            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(TAG_BITS, payload.nonce()));
            aes.updateAAD(aad(patientId, resourceId, version));
            return aes;
        } catch (GeneralSecurityException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Medical data could not be decrypted or failed integrity verification");
        } finally {
            if (aesKey != null) java.util.Arrays.fill(aesKey, (byte) 0);
        }
    }

    private byte[] aad(UUID patientId, UUID resourceId, int version) {
        return ("med-center:card:" + patientId + ":resource:" + resourceId + ":version:" + version)
                .getBytes(StandardCharsets.UTF_8);
    }

    public record KeyMaterial(byte[] publicKey, byte[] privateKey) { }
    public record EncryptionContext(byte[] encapsulation, byte[] nonce, Cipher cipher) { }
}
