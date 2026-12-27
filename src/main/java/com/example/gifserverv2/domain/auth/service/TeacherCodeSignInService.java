package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;

/** 모든 선생님이 공유하는 인증번호와 이름으로 로그인한다. */
@Slf4j
@Service
public class TeacherCodeSignInService {

    private final UserRepository userRepository;
    private final AuthService authService;
    private final TeacherCodeAttemptGuard attemptGuard;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.teacher-access-code:}")
    private String teacherAccessCode;

    public TeacherCodeSignInService(UserRepository userRepository, AuthService authService,
                                    TeacherCodeAttemptGuard attemptGuard, PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.authService = authService;
        this.attemptGuard = attemptGuard;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    // 시도 제한(Redis)과 인증번호 비교는 DB 커넥션 없이 하고, 계정 해석부터 토큰 발급까지만 트랜잭션으로 묶는다.
    public SignInResult signIn(String code, String name, String clientIp, String previousRefreshToken) {
        if (teacherAccessCode == null || teacherAccessCode.isBlank()) {
            throw AuthException.teacherCodeLoginDisabled();
        }

        String normalizedName = UserEntity.normalizeName(name);
        if (normalizedName.isEmpty()) {
            throw AuthException.invalidTeacherName();
        }
        if (normalizedName.length() > UserEntity.MAX_NAME_LENGTH) {
            throw AuthException.teacherNameTooLong();
        }

        if (!attemptGuard.tryAcquire(clientIp, normalizedName)) {
            log.warn("Teacher code login blocked by rate limit: ip={}", clientIp);
            throw AuthException.tooManyTeacherCodeAttempts();
        }
        if (!matchesAccessCode(code)) {
            log.warn("Teacher code login failed: ip={}", clientIp);
            throw AuthException.invalidTeacherCode();
        }
        attemptGuard.release(clientIp, normalizedName);

        return transactionTemplate.execute(status -> {
            UserEntity user = resolveAccount(normalizedName);
            user.assignDefaultTeacherRoleIfMissing();
            user.markTeacherCodeLinked();
            return authService.issueSignIn(user, previousRefreshToken);
        });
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

    // 동시에 들어온 역할 변경·로그인과 서로 덮어쓰지 않도록 같은 이름의 계정 행을 잠근 채 최신 값으로 판단한다.
    private UserEntity resolveAccount(String normalizedName) {
        List<UserEntity> sameName = userRepository.findAllByNameForUpdate(normalizedName);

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
        Optional<UserEntity> synthetic = userRepository.findByEmailForUpdate(syntheticEmail);
        if (synthetic.isPresent()) {
            UserEntity user = synthetic.get();
            if (isBlockedAdmin(user)) {
                log.warn("Teacher code login rejected for admin account: userId={}", user.getId());
                throw AuthException.adminAccountMustUseOAuth();
            }
            // 인증번호 계정은 이름을 바꿀 수 없지만, 혹시 다른 이름이 된 계정을 원래 이름의 다른 선생님에게 넘기지 않는다
            if (!isLinkableTeacher(user) || !normalizedName.equals(user.getName())) {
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
