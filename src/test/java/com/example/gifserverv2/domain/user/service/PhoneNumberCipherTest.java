package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.user.exception.ExternalProfileErrorCode;
import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumberCipherTest {

    static final String ENCRYPTION_KEY = "QUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUFBQUE=";
    static final String HASH_KEY = "QkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkI=";
    private static final Long USER_ID = 7L;

    private final PhoneNumberCipher cipher = new PhoneNumberCipher(ENCRYPTION_KEY, HASH_KEY);

    @Test
    void 같은_번호도_암호문은_매번_다르고_복호화하면_원래_번호다() {
        String first = cipher.encrypt("01012345678", USER_ID);
        String second = cipher.encrypt("01012345678", USER_ID);

        assertThat(first).isNotEqualTo(second);
        assertThat(first).doesNotContain("01012345678");
        assertThat(cipher.decrypt(first, USER_ID)).isEqualTo("01012345678");
        assertThat(cipher.decrypt(second, USER_ID)).isEqualTo("01012345678");
    }

    @Test
    void 해시는_같은_번호면_같고_다른_번호면_다르다() {
        String hash = cipher.hash("01012345678");

        assertThat(hash).isEqualTo(cipher.hash("01012345678"));
        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(hash).isNotEqualTo(cipher.hash("01012345679"));
    }

    @Test
    void 해시_키가_다르면_해시도_다르다() {
        PhoneNumberCipher other = new PhoneNumberCipher(ENCRYPTION_KEY, ENCRYPTION_KEY);

        assertThat(other.hash("01012345678")).isNotEqualTo(cipher.hash("01012345678"));
    }

    @Test
    void 키가_없으면_사용할_수_없고_503이다() {
        PhoneNumberCipher missing = new PhoneNumberCipher("", "");

        assertThat(missing.isAvailable()).isFalse();
        assertUnavailable(() -> missing.encrypt("01012345678", USER_ID));
        assertUnavailable(() -> missing.hash("01012345678"));
        assertUnavailable(() -> missing.decrypt("anything", USER_ID));
    }

    @Test
    void 키가_한쪽만_있거나_32바이트가_아니거나_Base64가_아니면_사용할_수_없다() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThat(new PhoneNumberCipher(ENCRYPTION_KEY, "").isAvailable()).isFalse();
        assertThat(new PhoneNumberCipher(null, HASH_KEY).isAvailable()).isFalse();
        assertThat(new PhoneNumberCipher(shortKey, HASH_KEY).isAvailable()).isFalse();
        assertThat(new PhoneNumberCipher("not-base64!!", HASH_KEY).isAvailable()).isFalse();
        assertThat(cipher.isAvailable()).isTrue();
    }

    @Test
    void 변조되었거나_다른_키로_만든_암호문은_복호화가_503이다() {
        String encrypted = cipher.encrypt("01012345678", USER_ID);
        byte[] bytes = Base64.getDecoder().decode(encrypted);
        bytes[bytes.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(bytes);
        PhoneNumberCipher otherKey = new PhoneNumberCipher(HASH_KEY, HASH_KEY);

        assertUnavailable(() -> cipher.decrypt(tampered, USER_ID));
        assertUnavailable(() -> otherKey.decrypt(encrypted, USER_ID));
        assertUnavailable(() -> cipher.decrypt("%%%", USER_ID));
        assertUnavailable(() -> cipher.decrypt("AAAA", USER_ID));
    }

    @Test
    void 다른_사용자_id로는_복호화가_503이다() {
        String encrypted = cipher.encrypt("01012345678", USER_ID);

        assertUnavailable(() -> cipher.decrypt(encrypted, 8L));
    }

    private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ExternalProfileException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(503);
                    assertThat(e.getErrorCode()).isEqualTo(ExternalProfileErrorCode.EXTERNAL_PROFILE_UNAVAILABLE);
                });
    }
}
