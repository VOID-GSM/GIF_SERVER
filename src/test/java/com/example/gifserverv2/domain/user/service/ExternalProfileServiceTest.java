package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.request.CreateExternalProfileRequest;
import com.example.gifserverv2.domain.auth.dto.response.CreateExternalProfileResponse;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ExternalProfileJpaEntity;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.exception.ExternalProfileErrorCode;
import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import com.example.gifserverv2.domain.user.repository.ExternalProfileJpaRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.exception.ConstraintViolations;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.external-profile.encryption-key=" + PhoneNumberCipherTest.ENCRYPTION_KEY,
        "app.external-profile.hash-key=" + PhoneNumberCipherTest.HASH_KEY,
        "app.external-profile.purge-at=2099-01-08T23:59:00+09:00"
})
@Import({ExternalProfileService.class, ExternalProfileGuard.class, PhoneNumberCipher.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ExternalProfileServiceTest {

    private static final String PAST = "2020-01-01T00:00:00+09:00";

    @Autowired ExternalProfileService externalProfileService;
    @Autowired ExternalProfileGuard externalProfileGuard;
    @Autowired PhoneNumberCipher phoneNumberCipher;
    @Autowired ExternalProfileJpaRepository externalProfileJpaRepository;
    @Autowired UserRepository userRepository;

    @AfterEach
    void tearDown() {
        externalProfileJpaRepository.deleteAll();
        userRepository.deleteAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {"010-1234-5678", "010 1234 5678", "(010)12345678", " 01012345678 ", "+82 10-1234-5678",
            "+82 010-1234-5678", "821012345678"})
    void 전화번호는_숫자만_남겨_저장하고_암호문과_해시로_저장한다(String phone) {
        UserEntity user = saveExternal("ext@gmail.com");

        CreateExternalProfileResponse response = externalProfileService.create(principal(user), request("  홍길동 ", phone));

        assertThat(response.profileCompleted()).isTrue();
        assertThat(response.name()).isEqualTo("홍길동");
        assertThat(response.maskedPhone()).isEqualTo("010-****-5678");
        assertThat(response.termsAgreedAt()).isNotNull();

        ExternalProfileJpaEntity saved = externalProfileJpaRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("홍길동");
        assertThat(saved.getPhoneEncrypted()).doesNotContain("01012345678");
        assertThat(phoneNumberCipher.decrypt(saved.getPhoneEncrypted(), user.getId())).isEqualTo("01012345678");
        assertThat(saved.getPhoneHash()).isEqualTo(phoneNumberCipher.hash("01012345678"));
        assertThat(saved.isOver14Confirmed()).isTrue();
        assertThat(saved.getTermsAgreedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(saved.getPurgedAt()).isNull();
    }

    @Test
    void 열자리_번호도_받는다() {
        UserEntity user = saveExternal("ext@gmail.com");

        CreateExternalProfileResponse response = externalProfileService.create(principal(user), request("홍길동", "016-123-4567"));

        assertThat(response.maskedPhone()).isEqualTo("016-***-4567");
    }

    @ParameterizedTest
    @ValueSource(strings = {"090-1234-5678", "080 1234 5678", "07012345678", "+81 90-1234-5678", "+81 090-1234-5678",
            "819012345678"})
    void 일본_휴대전화번호도_받고_국내_형식으로_저장한다(String phone) {
        UserEntity user = saveExternal("ext@gmail.com");

        CreateExternalProfileResponse response = externalProfileService.create(principal(user), request("야마다", phone));

        String expected = phone.replaceAll("\\D", "").replaceFirst("^810?", "0");
        assertThat(response.maskedPhone()).isEqualTo(expected.substring(0, 3) + "-****-" + expected.substring(7));
        ExternalProfileJpaEntity saved = externalProfileJpaRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(phoneNumberCipher.decrypt(saved.getPhoneEncrypted(), user.getId())).isEqualTo(expected);
    }

    @Test
    void 국가번호를_붙인_같은_일본_번호는_409_PHONE_ALREADY_REGISTERED다() {
        UserEntity first = saveExternal("first@gmail.com");
        UserEntity second = saveExternal("second@gmail.com");
        externalProfileService.create(principal(first), request("야마다", "090-1234-5678"));

        assertCode(() -> externalProfileService.create(principal(second), request("다나카", "+81 90-1234-5678")),
                HttpStatus.CONFLICT, ExternalProfileErrorCode.PHONE_ALREADY_REGISTERED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0212345678", "0101234567890", "01512345678", "010123456", "---", "abc", "0312345678",
            "0901234567", "090123456789", "+81 3-1234-5678", "+1 212-555-0100", "+82 90-1234-5678",
            "+81 10-1234-5678"})
    void 형식이_틀린_전화번호는_400_INVALID_PHONE이고_저장하지_않는다(String phone) {
        UserEntity user = saveExternal("ext@gmail.com");

        assertCode(() -> externalProfileService.create(principal(user), request("홍길동", phone)),
                HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.INVALID_PHONE);
        assertThat(externalProfileJpaRepository.count()).isZero();
    }

    @Test
    void 공백만_있는_이름은_400_INVALID_NAME이다() {
        UserEntity user = saveExternal("ext@gmail.com");

        assertCode(() -> externalProfileService.create(principal(user), request("　 ", "01012345678")),
                HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.INVALID_NAME);
    }

    @Test
    void 동의하지_않았거나_만14세_미만이면_400이다() {
        UserEntity user = saveExternal("ext@gmail.com");

        assertCode(() -> externalProfileService.create(principal(user),
                        new CreateExternalProfileRequest("홍길동", "01012345678", false, true)),
                HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.TERMS_NOT_AGREED);
        assertCode(() -> externalProfileService.create(principal(user),
                        new CreateExternalProfileRequest("홍길동", "01012345678", true, null)),
                HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.UNDER_14);
        assertThat(externalProfileJpaRepository.count()).isZero();
    }

    @Test
    void 다른_계정이_형식만_다른_같은_번호를_쓰면_409_PHONE_ALREADY_REGISTERED다() {
        UserEntity first = saveExternal("first@gmail.com");
        UserEntity second = saveExternal("second@gmail.com");
        externalProfileService.create(principal(first), request("홍길동", "010-1234-5678"));

        assertCode(() -> externalProfileService.create(principal(second), request("김철수", "01012345678")),
                HttpStatus.CONFLICT, ExternalProfileErrorCode.PHONE_ALREADY_REGISTERED);
        assertThat(externalProfileJpaRepository.existsByUserId(second.getId())).isFalse();
    }

    @Test
    void 같은_계정이_다시_입력하면_다른_번호여도_409_PROFILE_ALREADY_COMPLETED이고_기존_값이_그대로다() {
        UserEntity user = saveExternal("ext@gmail.com");
        externalProfileService.create(principal(user), request("홍길동", "01012345678"));

        assertCode(() -> externalProfileService.create(principal(user), request("홍길순", "01099998888")),
                HttpStatus.CONFLICT, ExternalProfileErrorCode.PROFILE_ALREADY_COMPLETED);

        ExternalProfileJpaEntity saved = externalProfileJpaRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("홍길동");
        assertThat(externalProfileJpaRepository.count()).isEqualTo(1);
    }

    @Test
    void DB의_역할이_외부_사용자가_아니면_403_NOT_EXTERNAL_USER다() {
        UserEntity student = userRepository.save(new UserEntity("s1203@gsm.hs.kr", "김학생", "1203", Role.USER, "1"));
        AuthenticatedUser tokenSaysExternal = new AuthenticatedUser(student.getId(), student.getEmail(), student.getName(),
                null, Role.EXTERNAL, null, null, false, null);

        assertCode(() -> externalProfileService.create(tokenSaysExternal, request("홍길동", "01012345678")),
                HttpStatus.FORBIDDEN, ExternalProfileErrorCode.NOT_EXTERNAL_USER);
    }

    @Test
    void 인증_정보가_없거나_사용자가_없으면_401이다() {
        assertStatus(() -> externalProfileService.create(null, request("홍길동", "01012345678")), HttpStatus.UNAUTHORIZED);
        AuthenticatedUser ghost = new AuthenticatedUser(999_999L, "ghost@gmail.com", "유령", null, Role.EXTERNAL,
                null, null, false, null);
        assertStatus(() -> externalProfileService.create(ghost, request("홍길동", "01012345678")), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void 키가_없으면_503이고_저장하지_않는다() {
        UserEntity user = saveExternal("ext@gmail.com");
        ExternalProfileService withoutKeys = new ExternalProfileService(externalProfileJpaRepository, userRepository,
                new PhoneNumberCipher("", ""), "2099-01-08T23:59:00+09:00");

        assertCode(() -> withoutKeys.create(principal(user), request("홍길동", "01012345678")),
                HttpStatus.SERVICE_UNAVAILABLE, ExternalProfileErrorCode.EXTERNAL_PROFILE_UNAVAILABLE);
        assertThat(externalProfileJpaRepository.count()).isZero();
    }

    @Test
    void 마스킹은_11자리_10자리_null을_처리한다() {
        assertThat(ExternalProfileService.maskPhone("01012341234")).isEqualTo("010-****-1234");
        assertThat(ExternalProfileService.maskPhone("0161231234")).isEqualTo("016-***-1234");
        assertThat(ExternalProfileService.maskPhone(null)).isNull();
    }

    @Test
    void 파기_시각_전에는_아무것도_지우지_않는다() {
        UserEntity user = saveExternal("ext@gmail.com");
        externalProfileService.create(principal(user), request("홍길동", "01012345678"));

        int purged = externalProfileService.purgeIfDue(externalProfileService.getPurgeAt().minusSeconds(1));

        assertThat(purged).isZero();
        ExternalProfileJpaEntity saved = externalProfileJpaRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("홍길동");
        assertThat(saved.getPhoneEncrypted()).isNotNull();
        assertThat(saved.getPhoneHash()).isNotNull();
        assertThat(saved.getPurgedAt()).isNull();
    }

    @Test
    void 파기_시각이_되면_이름_전화번호_해시를_지우고_행과_동의_기록은_남긴다() {
        UserEntity first = saveExternal("first@gmail.com");
        UserEntity second = saveExternal("second@gmail.com");
        externalProfileService.create(principal(first), request("홍길동", "01012345678"));
        externalProfileService.create(principal(second), request("김철수", "01087654321"));
        Instant purgeAt = externalProfileService.getPurgeAt();

        int purged = externalProfileService.purgeIfDue(purgeAt);

        assertThat(purged).isEqualTo(2);
        for (UserEntity user : new UserEntity[]{first, second}) {
            ExternalProfileJpaEntity saved = externalProfileJpaRepository.findByUserId(user.getId()).orElseThrow();
            assertThat(saved.getName()).isNull();
            assertThat(saved.getPhoneEncrypted()).isNull();
            assertThat(saved.getPhoneHash()).isNull();
            assertThat(saved.getPurgedAt()).isEqualTo(purgeAt);
            assertThat(saved.isPurged()).isTrue();
            assertThat(saved.isOver14Confirmed()).isTrue();
            assertThat(saved.getTermsAgreedAt()).isNotNull();
            assertThat(externalProfileJpaRepository.existsByUserId(user.getId())).isTrue();
            assertThat(externalProfileService.isProfileCompleted(reload(user))).isTrue();
        }
        assertThat(userRepository.count()).isEqualTo(2);

        assertThat(externalProfileService.purgeIfDue(purgeAt.plusSeconds(3600))).isZero();
        assertThat(externalProfileJpaRepository.findByUserId(first.getId()).orElseThrow().getPurgedAt()).isEqualTo(purgeAt);
    }

    @Test
    void 수집_기간이_끝나면_409_PROFILE_COLLECTION_CLOSED이고_파기된_번호로도_다시_받지_않는다() {
        UserEntity first = saveExternal("first@gmail.com");
        UserEntity late = saveExternal("late@gmail.com");
        externalProfileService.create(principal(first), request("홍길동", "01012345678"));
        ExternalProfileService closed = new ExternalProfileService(externalProfileJpaRepository, userRepository,
                phoneNumberCipher, PAST);
        assertThat(externalProfileService.purgeIfDue(externalProfileService.getPurgeAt())).isEqualTo(1);

        assertCode(() -> closed.create(principal(late), request("김철수", "01012345678")),
                HttpStatus.CONFLICT, ExternalProfileErrorCode.PROFILE_COLLECTION_CLOSED);
        assertCode(() -> closed.create(principal(first), request("홍길동", "01012345678")),
                HttpStatus.CONFLICT, ExternalProfileErrorCode.PROFILE_COLLECTION_CLOSED);
        assertThat(externalProfileJpaRepository.existsByUserId(late.getId())).isFalse();
    }

    @Test
    void 파기_시각_설정은_기본값이_2027년_1월_8일_23시59분_KST이고_비었거나_잘못되면_기본값을_쓴다() {
        Instant expected = OffsetDateTime.parse("2027-01-08T23:59:00+09:00").toInstant();

        assertThat(serviceWithPurgeAt(ExternalProfileService.DEFAULT_PURGE_AT).getPurgeAt()).isEqualTo(expected);
        assertThat(serviceWithPurgeAt("").getPurgeAt()).isEqualTo(expected);
        assertThat(serviceWithPurgeAt("tomorrow").getPurgeAt()).isEqualTo(expected);
        assertThat(expected).isEqualTo(Instant.parse("2027-01-08T14:59:00Z"));
    }

    @Test
    void 학생과_선생님은_항상_프로필_완료이고_외부_사용자는_입력해야_완료다() {
        UserEntity student = userRepository.save(new UserEntity("s1203@gsm.hs.kr", "김학생", "1203", Role.USER, "1"));
        UserEntity voidAdmin = new UserEntity("void@gmail.com", "보이드", null, Role.EXTERNAL);
        voidAdmin.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", null, false);
        voidAdmin = userRepository.save(voidAdmin);
        UserEntity external = saveExternal("ext@gmail.com");

        assertThat(externalProfileService.isProfileCompleted(student)).isTrue();
        assertThat(externalProfileService.isProfileCompleted(voidAdmin)).isTrue();
        assertThat(externalProfileService.isProfileCompleted(external)).isFalse();

        externalProfileService.create(principal(external), request("홍길동", "01012345678"));

        assertThat(externalProfileService.isProfileCompleted(reload(external))).isTrue();
    }

    @Test
    void 가드는_학생과_관리자를_통과시키고_프로필_없는_외부_사용자는_403_PROFILE_REQUIRED다() {
        UserEntity external = saveExternal("ext@gmail.com");
        AuthenticatedUser student = new AuthenticatedUser(1L, "s@gsm.hs.kr", "김학생", "1203", Role.USER,
                null, null, false, null);
        AuthenticatedUser admin = new AuthenticatedUser(2L, "t@gsm.hs.kr", "김선생", null, Role.ADMIN,
                AdminRole.MAJOR_TEACHER, null, false, null);

        assertThatCode(() -> externalProfileGuard.requireCompletedProfile(student)).doesNotThrowAnyException();
        assertThatCode(() -> externalProfileGuard.requireCompletedProfile(admin)).doesNotThrowAnyException();
        assertThatThrownBy(() -> externalProfileGuard.requireCompletedProfile(principal(external)))
                .isInstanceOfSatisfying(ExternalProfileException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(403);
                    assertThat(e.getCode()).isEqualTo("PROFILE_REQUIRED");
                });
    }

    @Test
    void 가드는_프로필을_입력한_외부_사용자와_파기된_프로필을_통과시킨다() {
        UserEntity external = saveExternal("ext@gmail.com");
        externalProfileService.create(principal(external), request("홍길동", "01012345678"));

        assertThatCode(() -> externalProfileGuard.requireCompletedProfile(principal(external))).doesNotThrowAnyException();

        externalProfileService.purgeIfDue(externalProfileService.getPurgeAt());

        assertThatCode(() -> externalProfileGuard.requireCompletedProfile(principal(external))).doesNotThrowAnyException();
    }

    @Test
    void 가드는_인증_정보가_없으면_401이다() {
        assertStatus(() -> externalProfileGuard.requireCompletedProfile(null), HttpStatus.UNAUTHORIZED);
        AuthenticatedUser noId = new AuthenticatedUser(null, "x@gmail.com", "x", null, Role.EXTERNAL,
                null, null, false, null);
        assertStatus(() -> externalProfileGuard.requireCompletedProfile(noId), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void 동시_요청의_UNIQUE_위반은_어느_제약인지에_따라_409로_바뀐다() {
        UserEntity first = saveExternal("first@gmail.com");
        UserEntity second = saveExternal("second@gmail.com");
        Instant now = Instant.now();
        externalProfileJpaRepository.saveAndFlush(ExternalProfileJpaEntity.create(first.getId(), "a", "enc", "hash-1", now));

        DataIntegrityViolationException sameUser = captureViolation(
                ExternalProfileJpaEntity.create(first.getId(), "b", "enc", "hash-2", now));
        DataIntegrityViolationException samePhone = captureViolation(
                ExternalProfileJpaEntity.create(second.getId(), "c", "enc", "hash-1", now));

        assertThat(ConstraintViolations.isUniqueViolation(sameUser)).isTrue();
        assertThat(ConstraintViolations.constraintName(samePhone)).containsIgnoringCase("uk_external_profile_phone_hash");
        assertThat(ExternalProfileService.duplicateException(sameUser)).get()
                .extracting(ExternalProfileException::getErrorCode)
                .isEqualTo(ExternalProfileErrorCode.PROFILE_ALREADY_COMPLETED);
        assertThat(ExternalProfileService.duplicateException(samePhone)).get()
                .extracting(ExternalProfileException::getErrorCode)
                .isEqualTo(ExternalProfileErrorCode.PHONE_ALREADY_REGISTERED);
        assertThat(ExternalProfileService.duplicateException(new DataIntegrityViolationException("x",
                new RuntimeException("Duplicate entry '7' for key 'external_profile.uk_external_profile_user'"))))
                .get()
                .extracting(ExternalProfileException::getErrorCode)
                .isEqualTo(ExternalProfileErrorCode.PROFILE_ALREADY_COMPLETED);
    }

    @Test
    void DB_원문_메시지가_없어도_Hibernate가_뽑은_제약_이름으로_409를_고른다() {
        DataIntegrityViolationException noMessage = new DataIntegrityViolationException("x",
                new ConstraintViolationException(null, new SQLException(), null,
                        ConstraintKind.UNIQUE,
                        "uk_external_profile_phone_hash"));

        assertThat(ExternalProfileService.duplicateException(noMessage)).get()
                .extracting(ExternalProfileException::getErrorCode)
                .isEqualTo(ExternalProfileErrorCode.PHONE_ALREADY_REGISTERED);
    }

    @Test
    void 두_UNIQUE가_아닌_무결성_위반은_409로_바꾸지_않는다() {
        UserEntity user = saveExternal("ext@gmail.com");
        DataIntegrityViolationException tooLong = captureViolation(
                ExternalProfileJpaEntity.create(user.getId(), "a".repeat(51), "enc", "hash-1", Instant.now()));

        assertThat(ExternalProfileService.duplicateException(tooLong)).isEmpty();
        assertThat(ConstraintViolations.isUniqueViolation(tooLong)).isFalse();
        assertThat(ExternalProfileService.duplicateException(new DataIntegrityViolationException("x",
                new RuntimeException("Cannot add or update a child row: a foreign key constraint fails "
                        + "(`gif`.`external_profile`, CONSTRAINT `fk_external_profile_user` FOREIGN KEY (`user_id`) "
                        + "REFERENCES `users` (`id`))")))).isEmpty();
    }

    private DataIntegrityViolationException captureViolation(ExternalProfileJpaEntity entity) {
        try {
            externalProfileJpaRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException e) {
            return e;
        }
        throw new AssertionError("Expected unique violation");
    }

    private ExternalProfileService serviceWithPurgeAt(String purgeAt) {
        return new ExternalProfileService(externalProfileJpaRepository, userRepository, phoneNumberCipher, purgeAt);
    }

    private UserEntity saveExternal(String email) {
        return userRepository.save(new UserEntity(email, "구글이름", null, Role.EXTERNAL));
    }

    private UserEntity reload(UserEntity user) {
        return userRepository.findById(user.getId()).orElseThrow();
    }

    private static AuthenticatedUser principal(UserEntity user) {
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getName(), null, Role.EXTERNAL,
                null, null, false, null);
    }

    private static CreateExternalProfileRequest request(String name, String phone) {
        return new CreateExternalProfileRequest(name, phone, true, true);
    }

    private static void assertCode(ThrowingCallable call, HttpStatus status, ExternalProfileErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ExternalProfileException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(status.value());
                    assertThat(e.getErrorCode()).isEqualTo(code);
                    assertThat(e.getCode()).isEqualTo(code.name());
                });
    }

    private static void assertStatus(ThrowingCallable call, HttpStatus status) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(status.value()));
    }
}
