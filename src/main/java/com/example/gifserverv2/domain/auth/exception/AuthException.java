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
}
