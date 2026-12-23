package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 외부 사용자 휴대전화번호 암호화(AES-256-GCM)와 중복 판정용 해시(HMAC-SHA256).
 * 암호화 키와 해시 키를 분리해 한쪽이 유출돼도 다른 쪽은 안전하게 둔다.
 * 사용자 id 를 AAD 로 묶어 암호문을 다른 행에 옮기면 복호화되지 않게 한다.
 * 키가 없거나 잘못되면 서버는 뜨고 이 기능만 503 으로 막는다.
 */
@Slf4j
@Component
public class PhoneNumberCipher {

    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom secureRandom = new SecureRandom();
    private final SecretKey encryptionKey;
    private final SecretKey hashKey;

    public PhoneNumberCipher(@Value("${app.external-profile.encryption-key:}") String encryptionKey,
                             @Value("${app.external-profile.hash-key:}") String hashKey) {
        byte[] encryptionKeyBytes = decodeKey(encryptionKey);
        byte[] hashKeyBytes = decodeKey(hashKey);
        if (encryptionKeyBytes == null || hashKeyBytes == null) {
            log.error("External profile keys are missing or invalid; profile submission is disabled");
            this.encryptionKey = null;
            this.hashKey = null;
            return;
        }
        this.encryptionKey = new SecretKeySpec(encryptionKeyBytes, "AES");
        this.hashKey = new SecretKeySpec(hashKeyBytes, HMAC_ALGORITHM);
    }

    public boolean isAvailable() {
        return encryptionKey != null && hashKey != null;
    }

    public String encrypt(String normalizedPhone, Long userId) {
        requireAvailable();
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(associatedData(userId));
            byte[] encrypted = cipher.doFinal(normalizedPhone.getBytes(StandardCharsets.UTF_8));
            byte[] stored = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
            return Base64.getEncoder().encodeToString(stored);
        } catch (GeneralSecurityException e) {
            log.error("Failed to encrypt external profile phone", e);
            throw ExternalProfileException.unavailable();
        }
    }

    public String decrypt(String stored, Long userId) {
        requireAvailable();
        try {
            byte[] bytes = Base64.getDecoder().decode(stored);
            if (bytes.length <= IV_BYTES) {
                throw new IllegalArgumentException("Stored value is too short");
            }
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES));
            cipher.updateAAD(associatedData(userId));
            byte[] plain = cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.error("Failed to decrypt external profile phone: {}", e.getClass().getSimpleName());
            throw ExternalProfileException.unavailable();
        }
    }

    public String hash(String normalizedPhone) {
        requireAvailable();
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(hashKey);
            return HexFormat.of().formatHex(mac.doFinal(normalizedPhone.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            log.error("Failed to hash external profile phone", e);
            throw ExternalProfileException.unavailable();
        }
    }

    private void requireAvailable() {
        if (!isAvailable()) {
            throw ExternalProfileException.unavailable();
        }
    }

    private static byte[] associatedData(Long userId) {
        return ByteBuffer.allocate(Long.BYTES).putLong(userId).array();
    }

    private static byte[] decodeKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64.strip());
            return bytes.length == KEY_BYTES ? bytes : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
