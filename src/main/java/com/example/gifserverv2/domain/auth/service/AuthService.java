package com.example.gifserverv2.domain.auth.service;

import com.example.gifserverv2.domain.auth.dto.request.OAuthSignInRequest;
import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.entity.RefreshTokenRevokeReason;
import com.example.gifserverv2.domain.auth.exception.AuthException;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.global.config.OAuthProperties;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import team.themoment.datagsm.sdk.oauth.DataGsmOAuthClient;
import team.themoment.datagsm.sdk.oauth.exception.DataGsmException;
import team.themoment.datagsm.sdk.oauth.model.AccountObjectType;
import team.themoment.datagsm.sdk.oauth.model.AccountRole;
import team.themoment.datagsm.sdk.oauth.model.AccountStatus;
import team.themoment.datagsm.sdk.oauth.model.Student;
import team.themoment.datagsm.sdk.oauth.model.StudentRole;
import team.themoment.datagsm.sdk.oauth.model.Teacher;
import team.themoment.datagsm.sdk.oauth.model.TokenResponse;
import team.themoment.datagsm.sdk.oauth.model.UserInfo;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final Pattern SCHOOL_EMAIL = Pattern.compile("[^@ ]+@gsm[.]hs[.]kr");
    private static final Pattern STUDENT_EMAIL = Pattern.compile("s[0-9][^@]*@gsm[.]hs[.]kr");
    private static final Set<String> STUDENT_INFO_SCOPES = Set.of("datagsm:student_read", "datagsm:self_read");

    private final DataGsmOAuthClient dataGsmOAuthClient;
    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final OAuthProperties oauthProperties;
    private final ExternalProfileService externalProfileService;
    private final TransactionTemplate transactionTemplate;
    private final RefreshTokenService refreshTokenService;

    @Value("${app.void-emails:}")
    private List<String> voidEmails;

    // 관리자 화면 테스트용(APP_ADMIN_EMAILS). 이 이메일의 학생 계정은 선생님(ADMIN)으로 로그인시킨다.
    @Value("${app.admin-emails:}")
    private List<String> adminEmails;

    public AuthService(DataGsmOAuthClient dataGsmOAuthClient,
                       UserRepository userRepository,
                       JwtTokenProvider jwtTokenProvider,
                       OAuthProperties oauthProperties,
                       ExternalProfileService externalProfileService,
                       PlatformTransactionManager transactionManager,
                       RefreshTokenService refreshTokenService) {
        this.dataGsmOAuthClient = dataGsmOAuthClient;
        this.userRepository = userRepository;
        this.jwtTokenProvider = jwtTokenProvider;
        this.oauthProperties = oauthProperties;
        this.externalProfileService = externalProfileService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.refreshTokenService = refreshTokenService;
    }

    public SignInResult signIn(OAuthSignInRequest request, String previousRefreshToken) {
        return signIn(request.authCode(), request.redirectUri(), request.codeVerifier(), previousRefreshToken);
    }

    // DataGSM 호출이 느려도 DB 커넥션을 붙잡지 않도록, 사용자 저장만 트랜잭션에서 한다
    public SignInResult signIn(String authCode, String redirectUri, String codeVerifier, String previousRefreshToken) {
        assertAllowedRedirectUri(redirectUri);

        try {
            TokenResponse tokenResponse = exchangeCodeForToken(authCode, redirectUri, codeVerifier);
            UserInfo userInfo = dataGsmOAuthClient.getUserInfo(tokenResponse.getAccessToken());

            String email = userInfo.getEmail();
            AccountObjectType objectType = userInfo.getObjectType();
            log.info("DataGSM userinfo received: id={}, objectType={}, role={}, status={}, hasStudent={}, hasTeacher={}, scopes={}",
                    userInfo.getId(), objectType, userInfo.getRole(), userInfo.getStatus(),
                    userInfo.getStudent() != null, userInfo.getTeacher() != null, tokenResponse.getScopes());

            if (userInfo.getStatus() != AccountStatus.ACTIVE) {
                log.warn("Inactive DataGSM account login blocked: email='{}', status={}", email, userInfo.getStatus());
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "승인이 완료되지 않은 계정입니다.");
            }

            String name = null;
            String studentNumber = null;
            String grade = null;
            Role assignedRole = Role.USER;
            boolean studentCouncil = false;
            boolean adminTestAccount = isAdminTestEmail(email);

            if (adminTestAccount && objectType == AccountObjectType.STUDENT && userInfo.getStudent() != null) {
                // 학생 계정이지만 학번·학년 검사(3학년 외부 사용자 처리 포함) 없이 선생님으로 처리한다
                name = userInfo.getStudent().getName();
                if (name == null || name.isBlank()) {
                    log.warn("Invalid admin test account info: email='{}'", email);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학생 정보가 유효하지 않습니다.");
                }
                log.warn("[AdminTest] Signing in student account listed in APP_ADMIN_EMAILS as teacher (ADMIN): email='{}'", email);
                assignedRole = Role.ADMIN;
            } else if (isTeacherAccount(userInfo, tokenResponse.getScopes())) {
                Teacher teacher = userInfo.getTeacher();
                if (objectType != AccountObjectType.TEACHER || teacher == null) {
                    log.warn("DataGSM account without linked teacher info signed in as teacher: email='{}', objectType={}, role={}, hasTeacher={}",
                            email, objectType, userInfo.getRole(), teacher != null);
                }

                name = resolveTeacherName(teacher, email);
                if (email == null || email.isBlank() || name == null || name.isBlank()) {
                    log.warn("Invalid teacher info: email='{}', name='{}'", email, name);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "선생님 정보가 유효하지 않습니다.");
                }

                assignedRole = Role.ADMIN;
            } else if (objectType == AccountObjectType.STUDENT) {
                Student student = userInfo.getStudent();
                if (student == null) {
                    log.warn("Student info missing in UserInfo: {}", userInfo);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학생 정보가 없습니다.");
                }

                name = student.getName();
                studentNumber = student.getStudentNumber() != null ? String.valueOf(student.getStudentNumber()).trim() : null;
                try {
                    Object g = student.getClass().getMethod("getGrade").invoke(student);
                    if (g != null) grade = String.valueOf(g).trim();
                } catch (Exception ignored) {
                }

                if (email == null || email.isBlank() || name == null || name.isBlank() || studentNumber == null || studentNumber.isBlank()) {
                    log.warn("Invalid student info: email='{}', name='{}', studentNumber='{}'", email, name, studentNumber);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학생 정보가 유효하지 않습니다.");
                }

                try {
                    Long.parseLong(studentNumber);
                } catch (NumberFormatException e) {
                    log.warn("Invalid studentNumber format: {}", studentNumber);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학번 형식이 유효하지 않습니다.", e);
                }

                if ("3".equals(grade)) {
                    // 3학년은 재학생 기능 대신 외부 사용자 기능만 쓴다 (#433)
                    log.info("Grade 3 student signed in as external user: email='{}'", email);
                    assignedRole = Role.EXTERNAL;
                } else {
                    studentCouncil = student.getRole() == StudentRole.STUDENT_COUNCIL;
                }
            } else {
                log.warn("Unsupported DataGSM account type login blocked: email='{}', objectType={}", email, objectType);
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "로그인할 수 없는 계정 유형입니다.");
            }

            String signInName = name;
            String signInStudentNumber = studentNumber;
            String signInGrade = grade;
            Role signInRole = assignedRole;
            boolean signInStudentCouncil = studentCouncil;
            return transactionTemplate.execute(status -> {
                UserEntity user = signInRole == Role.EXTERNAL
                        ? findOrCreateThirdGradeUser(email, signInName)
                        : findOrCreateUser(email, signInName, signInStudentNumber, signInRole, signInGrade, signInStudentCouncil);
                // 로그인 실패 시에는 이전 refresh token 을 건드리지 않도록 사용자 저장이 끝난 뒤 발급한다
                IssuedRefreshToken refreshToken = refreshTokenService.issue(user.getId(), previousRefreshToken);
                return new SignInResult(toSignInResponse(jwtTokenProvider.createToken(user), user), refreshToken);
            });
        } catch (DataGsmException e) {
            throw toDataGsmFailure(e, false);
        }
    }

    private TokenResponse exchangeCodeForToken(String authCode, String redirectUri, String codeVerifier) {
        try {
            return dataGsmOAuthClient.exchangeCodeForToken(authCode, redirectUri, codeVerifier);
        } catch (DataGsmException e) {
            throw toDataGsmFailure(e, true);
        }
    }

    // DataGSM 상태를 그대로 내보내면 401·429·5xx가 우리 세션 만료나 우리 서버 장애로 읽히므로 바꿔서 응답한다
    private AuthException toDataGsmFailure(DataGsmException e, boolean codeExchange) {
        log.warn("DataGSM OAuth error: codeExchange={}, status={}, errorCode={}, message={}",
                codeExchange, e.getStatusCode(), e.getErrorCode(), e.getMessage());
        int status = e.getStatusCode();
        if (!e.hasStatusCode() || status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            return AuthException.dataGsmUnavailable();
        }
        // 401·403은 우리 client_id·secret 오류라 다시 로그인해도 풀리지 않으므로 인가 코드 오류로 보지 않는다
        if (codeExchange && status == HttpStatus.BAD_REQUEST.value()) {
            return AuthException.dataGsmAuthCodeInvalid();
        }
        return AuthException.dataGsmBadGateway();
    }

    @Transactional
    public SignInResult signInWithGoogle(String accessToken, Map userInfo, String previousRefreshToken) {
        String email = userInfo.get("email") != null ? userInfo.get("email").toString() : null;
        String name = userInfo.get("name") != null ? userInfo.get("name").toString() : null;

        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google 사용자 이메일을 가져오지 못했습니다.");
        }

        if (!isEmailVerified(userInfo)) {
            log.warn("Google login blocked for unverified email: email='{}'", email);
            throw AuthException.googleEmailNotVerified();
        }

        String displayName = (name != null && !name.isBlank()) ? name : email.split("@")[0];

        UserEntity user = isVoidEmail(email)
                ? findOrCreateVoidAdmin(email, displayName)
                : findOrCreateExternalUser(email, displayName);
        return issueSignIn(user, previousRefreshToken);
    }

    /** 로그인이 끝난 사용자에게 accessToken과 refresh token을 발급한다. 호출한 쪽의 트랜잭션에 합류한다. */
    @Transactional
    public SignInResult issueSignIn(UserEntity user, String previousRefreshToken) {
        IssuedRefreshToken refreshToken = refreshTokenService.issue(user.getId(), previousRefreshToken);
        return new SignInResult(toSignInResponse(jwtTokenProvider.createToken(user), user), refreshToken);
    }

    private OAuthSignInResponse toSignInResponse(String accessToken, UserEntity user) {
        return new OAuthSignInResponse(
                accessToken,
                jwtTokenProvider.getAccessTokenValiditySeconds(),
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getStudentNumber(),
                user.getGrade(),
                user.getRole().name(),
                AccountType.of(user).name(),
                user.getAdminRole() != null ? user.getAdminRole().name() : null,
                user.getAdminTeam(),
                user.isGradeHead(),
                user.isStudentCouncil(),
                user.getClientRole() != null ? user.getClientRole().name() : null,
                externalProfileService.isProfileCompleted(user),
                user.isTermsAgreed(),
                null);
    }

    /**
     * APP_ADMIN_EMAILS에서 빠진 학생 이메일 계정에 남은 선생님 권한을 회수한다.
     * 목록은 재기동해야 바뀌므로 기동할 때 부르면 다음 DataGSM 로그인을 기다리지 않는다.
     * 테스트 계정은 학번·학년 없이 저장되므로 refresh token 을 폐기해, DataGSM으로 다시 로그인해 학번·학년과 역할을 받게 한다.
     */
    @Transactional
    public int revokeRemovedAdminTestAccounts() {
        List<UserEntity> removed = userRepository.findAllWithAdminAccess().stream()
                .filter(this::isRemovedAdminTestAccount)
                .toList();
        for (UserEntity user : removed) {
            Role role = "3".equals(user.getGrade()) ? Role.EXTERNAL : Role.USER;
            log.warn("[AdminTest] Revoking teacher role of student account removed from APP_ADMIN_EMAILS: userId={}, email='{}', role={}",
                    user.getId(), user.getEmail(), role);
            user.revokeAdminRole(role);
        }
        // 토큰 폐기는 영속성 컨텍스트를 비우므로 모든 계정의 역할 변경을 끝낸 뒤 한다
        for (UserEntity user : removed) {
            refreshTokenService.revokeAll(user.getId(), RefreshTokenRevokeReason.ROLE_REVOKED);
        }
        return removed.size();
    }

    private boolean isRemovedAdminTestAccount(UserEntity user) {
        String email = user.getEmail();
        return email != null
                && STUDENT_EMAIL.matcher(email.trim().toLowerCase(Locale.ROOT)).matches()
                && user.getAdminRole() != AdminRole.VOID
                && !isAdminTestEmail(email)
                && !isVoidEmail(email);
    }

    @Transactional(readOnly = true)
    public UserEntity requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
    }

    @Transactional(readOnly = true)
    public String renewToken(Long userId) {
        UserEntity user = requireUser(userId);
        return jwtTokenProvider.createToken(user);
    }

    public void assertAllowedRedirectUri(String redirectUri) {
        if (redirectUri == null || redirectUri.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "허용되지 않은 redirectUri입니다.");
        }
        List<String> allowed = oauthProperties.getDatagsm().getRedirectUris();

        if (!allowed.contains(redirectUri)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "허용되지 않은 redirectUri입니다.");
        }
    }

    private UserEntity findOrCreateVoidAdmin(String email, String name) {
        UserEntity user = userRepository.findByEmail(email)
                .orElseGet(() -> userRepository.save(new UserEntity(email, name, null, Role.EXTERNAL)));
        if (user.getEffectiveRole() == Role.USER) {
            log.warn("Google admin login blocked for student account: email='{}'", email);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "교내 계정은 DataGSM 로그인을 이용해주세요.");
        }
        user.updateAdminAdditionalInfo(AdminRole.VOID, user.getName(), user.getAdminTeam(), user.isGradeHead());
        return user;
    }

    private boolean isEmailVerified(Map<?, ?> userInfo) {
        return Boolean.parseBoolean(String.valueOf(userInfo.get("email_verified")));
    }

    private UserEntity findOrCreateExternalUser(String email, String name) {
        return userRepository.findByEmail(email)
                .map(existing -> {
                    // VOID 이메일에서 빠진 교외 Google 계정은 외부 사용자로 되돌린다
                    if (existing.getAdminRole() == AdminRole.VOID && !isVoidEmail(email)
                            && !SCHOOL_EMAIL.matcher(email).matches()) {
                        existing.revokeAdminRole(Role.EXTERNAL);
                    }
                    if (existing.getEffectiveRole() != Role.EXTERNAL) {
                        log.warn("Google login blocked for non-external account: email='{}'", email);
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "교내 계정은 DataGSM 로그인을 이용해주세요.");
                    }
                    return existing;
                })
                .orElseGet(() -> userRepository.save(new UserEntity(email, name, null, Role.EXTERNAL)));
    }

    private boolean isTeacherAccount(UserInfo userInfo, List<String> grantedScopes) {
        if (userInfo.getObjectType() == AccountObjectType.TEACHER || userInfo.getTeacher() != null) {
            return true;
        }
        AccountRole role = userInfo.getRole();
        return userInfo.getStudent() == null
                && (role == AccountRole.ADMIN || role == AccountRole.ROOT || isUnlinkedStaffAccount(userInfo))
                && canReadStudentInfo(grantedScopes)
                && !isRegisteredStudent(userInfo.getEmail());
    }

    // DataGSM 은 선생님 정보가 연결되지 않은 계정을 objectType=STUDENT, role=USER 로 내려준다.
    // 학생 이메일은 s+숫자(예: s24001)이므로 그 외 교내 이메일만 선생님으로 본다.
    private boolean isUnlinkedStaffAccount(UserInfo userInfo) {
        if (userInfo.getObjectType() != AccountObjectType.STUDENT || userInfo.getEmail() == null) {
            return false;
        }
        String email = userInfo.getEmail().trim().toLowerCase(Locale.ROOT);
        return SCHOOL_EMAIL.matcher(email).matches() && !STUDENT_EMAIL.matcher(email).matches();
    }

    // 이 scope 가 없으면 학생 계정도 student 가 null 로 내려와 학생이 아니라고 판단할 수 없다
    private boolean canReadStudentInfo(List<String> grantedScopes) {
        return grantedScopes.stream().anyMatch(STUDENT_INFO_SCOPES::contains);
    }

    // DataGSM 에서 학생 연결이 끊긴 학생·졸업생이 관리자가 되는 것을 막는다
    private boolean isRegisteredStudent(String email) {
        return userRepository.findByEmail(email)
                .filter(user -> user.getEffectiveRole() == Role.USER)
                .map(UserEntity::getStudentNumber)
                .filter(studentNumber -> !studentNumber.isBlank())
                .isPresent();
    }

    private String resolveTeacherName(Teacher teacher, String email) {
        if (teacher != null) {
            return teacher.getName();
        }
        if (email == null || email.isBlank()) {
            return null;
        }
        return userRepository.findByEmail(email)
                .map(UserEntity::getName)
                .filter(existingName -> existingName != null && !existingName.isBlank())
                .orElseGet(() -> email.split("@")[0]);
    }

    private boolean isAdminTestEmail(String email) {
        return containsEmail(adminEmails, email);
    }

    private boolean isVoidEmail(String email) {
        return containsEmail(voidEmails, email);
    }

    private boolean containsEmail(List<String> emails, String email) {
        if (email == null || emails == null) {
            return false;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return emails.stream()
                .filter(candidate -> candidate != null && !candidate.isBlank())
                .anyMatch(candidate -> candidate.trim().toLowerCase(Locale.ROOT).equals(normalized));
    }

    /**
     * 인증번호 로그인으로 먼저 만든 선생님 계정이 같은 이름으로 하나뿐이면, DataGSM 첫 로그인 때 그 계정을 실제 이메일로 바꿔 이어 쓴다.
     * 그러지 않으면 같은 이름의 선생님 계정이 둘이 되어 이후 인증번호 로그인이 동명이인(409)으로 막히고 기존 기록도 나뉜다.
     */
    private Optional<UserEntity> adoptTeacherCodeAccount(String email, String name, String studentNumber, String grade) {
        List<UserEntity> candidates = userRepository.findAllByNameForUpdate(UserEntity.normalizeName(name)).stream()
                .filter(user -> TeacherCodeEmail.isSynthetic(user.getEmail()))
                .filter(user -> AdminRole.isSubjectTeacher(user.getAdminRole())
                        || (user.getRole() == Role.ADMIN && user.getAdminRole() == null && user.getClientRole() == null))
                .toList();
        if (candidates.size() != 1) {
            return Optional.empty();
        }
        UserEntity account = candidates.get(0);
        log.info("Teacher code account adopted by DataGSM login: userId={}", account.getId());
        account.changeEmail(email);
        // 다음 인증번호 로그인이 같은 계정을 찾도록 정규화한 이름으로 저장한다
        account.updateProfile(UserEntity.normalizeName(name), studentNumber, grade);
        return Optional.of(account);
    }

    private UserEntity findOrCreateThirdGradeUser(String email, String name) {
        boolean isVoidUser = isVoidEmail(email);
        UserEntity user = userRepository.findByEmail(email)
                .map(existing -> {
                    // 학번·학년은 바꾸지 않는다. 2학년 때 참여한 프로젝트가 학년별 집계에서 3학년으로 옮겨 가지 않게 한다
                    // clientRole 이 남아 있으면 USER 로 판단되므로 지운다
                    if (existing.getClientRole() != null) {
                        existing.updateClientAdditionalInfo(null);
                    }
                    if (existing.getAdminRole() != null && !isVoidUser) {
                        existing.revokeAdminRole(Role.EXTERNAL);
                    }
                    existing.setRole(Role.EXTERNAL);
                    return existing;
                })
                .orElseGet(() -> userRepository.save(new UserEntity(email, name, null, Role.EXTERNAL)));
        if (isVoidUser) {
            user.updateAdminAdditionalInfo(AdminRole.VOID, user.getName(), user.getAdminTeam(), user.isGradeHead());
        }
        user.updateStudentCouncil(false);
        return user;
    }

    private UserEntity findOrCreateUser(String email, String name, String studentNumber, Role role, String grade,
                                        boolean studentCouncil) {
        boolean isVoidUser = isVoidEmail(email);
        // 학생회는 학생(USER)에게만 의미가 있다. 선생님·VOID 로 저장되는 계정에는 남기지 않는다
        boolean syncedStudentCouncil = studentCouncil && role == Role.USER && !isVoidUser;

        UserEntity user = userRepository.findByEmail(email)
                .map(existing -> {
                    existing.updateProfile(name, studentNumber, grade);
                    if (existing.getRole() != role) {
                        existing.setRole(role);
                    }
                    // 학생으로 쓰던 계정은 clientRole 이 남아 있으면 USER 로 판단되므로 지운다
                    // (updateClientAdditionalInfo 가 role 을 USER 로 되돌리므로 다시 ADMIN 으로 맞춘다)
                    if (role == Role.ADMIN && existing.getClientRole() != null) {
                        existing.updateClientAdditionalInfo(null);
                        existing.setRole(role);
                    }
                    if (isVoidUser) {
                        existing.updateAdminAdditionalInfo(AdminRole.VOID, existing.getName(), existing.getAdminTeam(), existing.isGradeHead());
                    } else if (existing.getAdminRole() != null
                            && (role == Role.USER || existing.getAdminRole() == AdminRole.VOID)) {
                        // 관리자 테스트 이메일이나 VOID 이메일에서 빠진 계정에 남아 있던 관리자 권한을 회수한다
                        existing.revokeAdminRole(role);
                    }
                    return existing;
                })
                .or(() -> role == Role.ADMIN && !isVoidUser
                        ? adoptTeacherCodeAccount(email, name, studentNumber, grade)
                        : Optional.empty())
                .orElseGet(() -> {
                    UserEntity newUser = new UserEntity(email, name, studentNumber, role, grade);
                    if (isVoidUser) {
                        newUser.updateAdminAdditionalInfo(AdminRole.VOID, name, null, false);
                    }
                    return userRepository.save(newUser);
                });
        if (role == Role.ADMIN && !isVoidUser) {
            user.assignDefaultTeacherRoleIfMissing();
        }
        user.updateStudentCouncil(syncedStudentCouncil);
        return user;
    }
}