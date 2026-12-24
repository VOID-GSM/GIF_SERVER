package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.List;
import java.util.Optional;

/** 모든 선생님이 공유하는 인증번호와 이름으로 로그인한다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeacherCodeSignInService {

    private static final int MAX_NAME_LENGTH = 20;

    private final UserRepository userRepository;
    private final AuthService authService;
    private final TeacherCodeAttemptGuard attemptGuard;

    @Value("${app.teacher-access-code:}")
    private String teacherAccessCode;

    @Transactional
    public SignInResult signIn(String code, String name, String clientIp, String previousRefreshToken) {
        if (teacherAccessCode == null || teacherAccessCode.isBlank()) {
            throw AuthException.teacherCodeLoginDisabled();
        }
        if (attemptGuard.isBlocked(clientIp)) {
            log.warn("Teacher code login blocked by rate limit: ip={}", clientIp);
            throw AuthException.tooManyTeacherCodeAttempts();
        }
        if (!matchesAccessCode(code)) {
            attemptGuard.recordFailure(clientIp);
            log.warn("Teacher code login failed: ip={}", clientIp);
            throw AuthException.invalidTeacherCode();
        }

        String normalizedName = normalizeName(name);
        if (normalizedName.isEmpty()) {
            throw AuthException.invalidTeacherName();
        }
        if (normalizedName.length() > MAX_NAME_LENGTH) {
            throw AuthException.teacherNameTooLong();
        }

        UserEntity user = resolveAccount(normalizedName);
        user.markTeacherCodeLinked();
        return authService.issueSignIn(user, previousRefreshToken);
    }

    static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        // NFC는 macOS에서 입력한 NFD 한글을 맞추기 위해서다. strip()은 NBSP를 지우지 못하므로 공백을 먼저 합친다.
        return Normalizer.normalize(name, Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ")
                .strip();
    }

    // 다이제스트(항상 32바이트)끼리 비교해 입력 길이 정보도 새지 않게 한다.
    private boolean matchesAccessCode(String code) {
        if (code == null) {
            return false;
        }
        byte[] expected = TeacherCodeEmail.sha256(teacherAccessCode.strip());
        byte[] actual = TeacherCodeEmail.sha256(code.strip());
        return MessageDigest.isEqual(expected, actual);
    }

    private UserEntity resolveAccount(String normalizedName) {
        List<UserEntity> sameName = userRepository.findAllByNameOrderByIdAsc(normalizedName);

        Optional<UserEntity> blocked = sameName.stream().filter(TeacherCodeSignInService::isBlockedAdmin).findFirst();
        if (blocked.isPresent()) {
            log.warn("Teacher code login rejected for admin account: userId={}", blocked.get().getId());
            throw AuthException.adminAccountMustUseOAuth();
        }

        List<UserEntity> linkable = sameName.stream().filter(TeacherCodeSignInService::isLinkableTeacher).toList();
        if (linkable.size() > 1) {
            log.warn("Teacher code login rejected for duplicate teacher name: userIds={}",
                    linkable.stream().map(UserEntity::getId).toList());
            throw AuthException.duplicateTeacherName();
        }
        if (linkable.size() == 1) {
            return linkable.get(0);
        }

        String syntheticEmail = TeacherCodeEmail.of(normalizedName);
        Optional<UserEntity> synthetic = userRepository.findByEmail(syntheticEmail);
        if (synthetic.isPresent()) {
            UserEntity user = synthetic.get();
            if (isBlockedAdmin(user)) {
                log.warn("Teacher code login rejected for admin account: userId={}", user.getId());
                throw AuthException.adminAccountMustUseOAuth();
            }
            if (!isLinkableTeacher(user)) {
                log.warn("Teacher code login rejected for non-teacher account: userId={}", user.getId());
                throw AuthException.teacherCodeLoginNotAllowed();
            }
            return user;
        }

        try {
            return userRepository.saveAndFlush(new UserEntity(syntheticEmail, normalizedName, null, Role.ADMIN));
        } catch (DataIntegrityViolationException e) {
            log.warn("Teacher code account creation conflicted: {}", e.getMostSpecificCause().getMessage());
            throw AuthException.teacherAccountConflict();
        }
    }

    private static boolean isBlockedAdmin(UserEntity user) {
        AdminRole adminRole = user.getAdminRole();
        return adminRole == AdminRole.MASTER || adminRole == AdminRole.VOID;
    }

    private static boolean isLinkableTeacher(UserEntity user) {
        if (AdminRole.isSubjectTeacher(user.getAdminRole())) {
            return true;
        }
        return user.getRole() == Role.ADMIN && user.getAdminRole() == null && user.getClientRole() == null;
    }
}
