package com.example.gifserverv2.domain.auth.exception;

public enum AuthErrorCode {
    REFRESH_TOKEN_MISSING,
    REFRESH_TOKEN_INVALID,
    REFRESH_TOKEN_EXPIRED,
    REFRESH_TOKEN_REUSED,
    USER_NOT_FOUND
}
