package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.request.CreateExternalProfileRequest;
import com.example.gifserverv2.domain.auth.dto.response.CreateExternalProfileResponse;
import com.example.gifserverv2.domain.user.entity.ExternalProfileJpaEntity;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.exception.ExternalProfileException;
import com.example.gifserverv2.domain.user.repository.ExternalProfileJpaRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.exception.ConstraintViolations;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 외부 사용자 이름·휴대전화번호 수집과 파기 (#351).
 * UserService 가 이 서비스를 쓰므로 순환을 피하려고 UserService 대신 UserRepository 를 직접 쓴다.
 */
@Slf4j
@Service
public class ExternalProfileService {

    static final String DEFAULT_PURGE_AT = "2027-01-08T23:59:00+09:00";
    private static final Pattern KOREA_MOBILE_PATTERN = Pattern.compile("^01[016789]\\d{7,8}$");
    private static final Pattern JAPAN_MOBILE_PATTERN = Pattern.compile("^0[789]0\\d{8}$");
    private static final Pattern COUNTRY_CODE_PATTERN = Pattern.compile("^(82|81)0?(\\d{9,10})$");
    private static final String USER_UNIQUE_CONSTRAINT = "uk_external_profile_user";
    private static final String PHONE_UNIQUE_CONSTRAINT = "uk_external_profile_phone_hash";

    private final ExternalProfileJpaRepository externalProfileJpaRepository;
    private final UserRepository userRepository;
    private final PhoneNumberCipher phoneNumberCipher;
    private final Instant purgeAt;

    public ExternalProfileService(ExternalProfileJpaRepository externalProfileJpaRepository,
                                  UserRepository userRepository,
                                  PhoneNumberCipher phoneNumberCipher,
                                  @Value("${app.external-profile.purge-at:" + DEFAULT_PURGE_AT + "}") String purgeAt) {
        this.externalProfileJpaRepository = externalProfileJpaRepository;
        this.userRepository = userRepository;
        this.phoneNumberCipher = phoneNumberCipher;
        this.purgeAt = parsePurgeAt(purgeAt);
    }

    @Transactional
    public CreateExternalProfileResponse create(AuthenticatedUser caller, CreateExternalProfileRequest request) {
        if (caller == null || caller.userId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
        }
        UserEntity user = userRepository.findById(caller.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
        if (user.getEffectiveRole() != Role.EXTERNAL) {
            throw ExternalProfileException.notExternalUser();
        }

        Instant now = Instant.now();
        if (!now.isBefore(purgeAt)) {
            throw ExternalProfileException.collectionClosed();
        }
        if (!phoneNumberCipher.isAvailable()) {
            throw ExternalProfileException.unavailable();
        }
        if (!Boolean.TRUE.equals(request.agreedTerms())) {
            throw ExternalProfileException.termsNotAgreed();
        }
        if (!Boolean.TRUE.equals(request.over14())) {
            throw ExternalProfileException.under14();
        }
        String name = normalizeName(request.name());
        String phone = normalizePhone(request.phone());

        if (externalProfileJpaRepository.existsByUserId(user.getId())) {
            throw ExternalProfileException.alreadyCompleted();
        }
        String phoneHash = phoneNumberCipher.hash(phone);
        if (externalProfileJpaRepository.existsByPhoneHash(phoneHash)) {
            throw ExternalProfileException.phoneAlreadyRegistered();
        }

        ExternalProfileJpaEntity profile = ExternalProfileJpaEntity.create(
                user.getId(), name, phoneNumberCipher.encrypt(phone, user.getId()), phoneHash, now);
        try {
            externalProfileJpaRepository.saveAndFlush(profile);
        } catch (DataIntegrityViolationException e) {
            ExternalProfileException duplicate = duplicateException(e).orElseThrow(() -> {
                log.warn("External profile save failed for userId={}", user.getId());
                return e;
            });
            log.warn("External profile unique violation for userId={}", user.getId());
            throw duplicate;
        }
        log.info("External profile created for userId={}", user.getId());
        return CreateExternalProfileResponse.from(profile, maskPhone(phone));
    }

    /** 학생·선생님은 항상 true. 외부 사용자는 프로필 행이 있으면 true (파기된 행 포함) */
    @Transactional(readOnly = true)
    public boolean isProfileCompleted(UserEntity user) {
        if (user.getEffectiveRole() != Role.EXTERNAL) {
            return true;
        }
        return externalProfileJpaRepository.existsByUserId(user.getId());
    }

    /** 파기 시각이 지났으면 아직 파기하지 않은 이름·전화번호를 모두 지운다. 여러 번 불러도 결과가 같다 */
    @Transactional
    public int purgeIfDue(Instant now) {
        if (now.isBefore(purgeAt)) {
            return 0;
        }
        if (!externalProfileJpaRepository.existsByPurgedAtIsNull()) {
            return 0;
        }
        int count = externalProfileJpaRepository.purgeAll(now);
        log.warn("[ExternalProfilePurge] Purged {} external profiles", count);
        return count;
    }

    public Instant getPurgeAt() {
        return purgeAt;
    }

    static String normalizeName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            throw ExternalProfileException.invalidName();
        }
        return name;
    }

    /** 숫자만 남기고 국가번호(+82 한국, +81 일본)는 0으로 바꿔 국내 형식으로 맞춘다. 한국 01X, 일본 070·080·090 휴대전화만 받는다 */
    static String normalizePhone(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        Matcher countryCode = COUNTRY_CODE_PATTERN.matcher(digits);
        if (countryCode.matches()) {
            String national = "0" + countryCode.group(2);
            Pattern mobile = "82".equals(countryCode.group(1)) ? KOREA_MOBILE_PATTERN : JAPAN_MOBILE_PATTERN;
            if (!mobile.matcher(national).matches()) {
                throw ExternalProfileException.invalidPhone();
            }
            return national;
        }
        if (!KOREA_MOBILE_PATTERN.matcher(digits).matches() && !JAPAN_MOBILE_PATTERN.matcher(digits).matches()) {
            throw ExternalProfileException.invalidPhone();
        }
        return digits;
    }

    /** 01012341234 → 010-****-1234, 0161231234 → 016-***-1234. 파기돼 null 이면 null */
    public static String maskPhone(String normalizedPhone) {
        if (normalizedPhone == null) {
            return null;
        }
        int length = normalizedPhone.length();
        if (length < 8) {
            return "*".repeat(length);
        }
        return normalizedPhone.substring(0, 3) + "-" + "*".repeat(length - 7) + "-"
                + normalizedPhone.substring(length - 4);
    }

    /**
     * 동시 요청으로 UNIQUE 에 걸린 경우. 같은 트랜잭션에서 다시 조회하면 실패한 INSERT 가 또 flush 되므로 제약 이름으로 구분한다.
     * 두 UNIQUE 가 아닌 위반(FK·길이 초과 등)은 비우고, 호출부가 원래 예외를 그대로 던진다
     */
    static Optional<ExternalProfileException> duplicateException(DataIntegrityViolationException e) {
        // Hibernate 가 뽑은 제약 이름을 먼저 보고, 뽑지 못한 경우를 위해 DB 원문 메시지도 함께 본다
        String constraintName = ConstraintViolations.constraintName(e);
        String message = e.getMostSpecificCause().getMessage();
        String lower = ((constraintName == null ? "" : constraintName) + " " + (message == null ? "" : message))
                .toLowerCase(Locale.ROOT);
        if (lower.contains(USER_UNIQUE_CONSTRAINT)) {
            return Optional.of(ExternalProfileException.alreadyCompleted());
        }
        if (lower.contains(PHONE_UNIQUE_CONSTRAINT)) {
            return Optional.of(ExternalProfileException.phoneAlreadyRegistered());
        }
        return Optional.empty();
    }

    private static Instant parsePurgeAt(String value) {
        if (value != null && !value.isBlank()) {
            try {
                return OffsetDateTime.parse(value.strip()).toInstant();
            } catch (DateTimeParseException e) {
                log.error("Invalid app.external-profile.purge-at; falling back to {}", DEFAULT_PURGE_AT);
            }
        }
        return OffsetDateTime.parse(DEFAULT_PURGE_AT).toInstant();
    }
}
