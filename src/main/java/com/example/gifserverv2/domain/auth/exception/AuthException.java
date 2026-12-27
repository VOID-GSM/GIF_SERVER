package com.example.gifserverv2.domain.auth.exception;

import com.example.gifserverv2.global.exception.ErrorCodeProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class AuthException extends ResponseStatusException implements ErrorCodeProvider {

    private final AuthErrorCode errorCode;

    private AuthException(HttpStatus status, AuthErrorCode errorCode, String message) {
        super(status, message);
        this.errorCode = errorCode;
    }

    @Override
    public String getCode() {
        return errorCode.name();
    }

    public AuthErrorCode getErrorCode() {
        return errorCode;
    }

    public static AuthException refreshTokenMissing() {
        return new AuthException(HttpStatus.UNAUTHORIZED, AuthErrorCode.REFRESH_TOKEN_MISSING,
                "로그인 정보가 없습니다. 다시 로그인해 주세요.");
    }

    public static AuthException refreshTokenInvalid() {
        return new AuthException(HttpStatus.UNAUTHORIZED, AuthErrorCode.REFRESH_TOKEN_INVALID,
                "유효하지 않은 로그인 정보입니다. 다시 로그인해 주세요.");
    }

    public static AuthException refreshTokenExpired() {
        return new AuthException(HttpStatus.UNAUTHORIZED, AuthErrorCode.REFRESH_TOKEN_EXPIRED,
                "로그인이 만료되었습니다. 다시 로그인해 주세요.");
    }

    public static AuthException refreshTokenReused() {
        return new AuthException(HttpStatus.UNAUTHORIZED, AuthErrorCode.REFRESH_TOKEN_REUSED,
                "이미 사용된 로그인 정보입니다. 보안을 위해 모든 기기에서 로그아웃되었습니다.");
    }

    public static AuthException userNotFound() {
        return new AuthException(HttpStatus.UNAUTHORIZED, AuthErrorCode.USER_NOT_FOUND,
                "사용자를 찾을 수 없습니다.");
    }

    public static AuthException teacherCodeLoginDisabled() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.TEACHER_CODE_LOGIN_DISABLED,
                "선생님 인증번호 로그인을 사용할 수 없습니다.");
    }

    public static AuthException tooManyTeacherCodeAttempts() {
        return new AuthException(HttpStatus.TOO_MANY_REQUESTS, AuthErrorCode.TEACHER_CODE_TOO_MANY_ATTEMPTS,
                "인증번호를 너무 많이 틀렸습니다. 10분 후 다시 시도해주세요.");
    }

    public static AuthException invalidTeacherCode() {
        return new AuthException(HttpStatus.BAD_REQUEST, AuthErrorCode.TEACHER_CODE_INVALID,
                "인증번호가 올바르지 않습니다.");
    }

    public static AuthException invalidTeacherName() {
        return new AuthException(HttpStatus.BAD_REQUEST, AuthErrorCode.TEACHER_NAME_INVALID,
                "이름을 입력해주세요.");
    }

    public static AuthException teacherNameTooLong() {
        return new AuthException(HttpStatus.BAD_REQUEST, AuthErrorCode.TEACHER_NAME_INVALID,
                "이름은 50자 이하로 입력해주세요.");
    }

    public static AuthException adminAccountMustUseOAuth() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.TEACHER_CODE_ADMIN_ACCOUNT,
                "관리자 계정은 DataGSM 또는 Google 로그인을 이용해주세요.");
    }

    public static AuthException duplicateTeacherName() {
        return new AuthException(HttpStatus.CONFLICT, AuthErrorCode.TEACHER_NAME_DUPLICATED,
                "같은 이름의 선생님 계정이 여러 개 있습니다. DataGSM 로그인을 이용해주세요.");
    }

    public static AuthException teacherCodeLoginNotAllowed() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.TEACHER_CODE_ACCOUNT_NOT_ALLOWED,
                "인증번호 로그인을 사용할 수 없는 계정입니다.");
    }

    public static AuthException teacherAccountConflict() {
        return new AuthException(HttpStatus.CONFLICT, AuthErrorCode.TEACHER_CODE_ACCOUNT_CONFLICT,
                "같은 이름으로 동시에 로그인 중입니다. 잠시 후 다시 시도해주세요.");
    }

    public static AuthException teacherCodeNameFixed() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.TEACHER_CODE_NAME_FIXED,
                "인증번호로 만든 계정은 로그인할 때 쓴 이름을 바꿀 수 없습니다.");
    }

    public static AuthException termsNotRequired() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.TERMS_NOT_REQUIRED,
                "재학생만 약관 동의를 기록할 수 있습니다.");
    }

    public static AuthException dataGsmAuthCodeInvalid() {
        return new AuthException(HttpStatus.BAD_REQUEST, AuthErrorCode.DATAGSM_AUTH_CODE_INVALID,
                "DataGSM 인증이 만료되었거나 올바르지 않습니다. 다시 로그인해주세요.");
    }

    public static AuthException dataGsmUnavailable() {
        return new AuthException(HttpStatus.SERVICE_UNAVAILABLE, AuthErrorCode.DATAGSM_UNAVAILABLE,
                "DataGSM에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.");
    }

    public static AuthException dataGsmBadGateway() {
        return new AuthException(HttpStatus.BAD_GATEWAY, AuthErrorCode.DATAGSM_BAD_GATEWAY,
                "DataGSM 오류로 로그인하지 못했습니다. 잠시 후 다시 시도해주세요.");
    }

    public static AuthException googleEmailNotVerified() {
        return new AuthException(HttpStatus.FORBIDDEN, AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED,
                "Google에서 인증되지 않은 이메일로는 로그인할 수 없습니다.");
    }
}
