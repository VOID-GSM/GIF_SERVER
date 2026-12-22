package com.example.gifserverv2.domain.user.exception;

import com.example.gifserverv2.global.exception.ErrorCodeProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ExternalProfileException extends ResponseStatusException implements ErrorCodeProvider {

    private final ExternalProfileErrorCode errorCode;

    private ExternalProfileException(HttpStatus status, ExternalProfileErrorCode errorCode, String message) {
        super(status, message);
        this.errorCode = errorCode;
    }

    @Override
    public String getCode() {
        return errorCode.name();
    }

    public ExternalProfileErrorCode getErrorCode() {
        return errorCode;
    }

    public static ExternalProfileException profileRequired() {
        return new ExternalProfileException(HttpStatus.FORBIDDEN, ExternalProfileErrorCode.PROFILE_REQUIRED,
                "이 기능을 이용하려면 이름과 휴대전화번호를 먼저 입력해 주세요.");
    }

    public static ExternalProfileException notExternalUser() {
        return new ExternalProfileException(HttpStatus.FORBIDDEN, ExternalProfileErrorCode.NOT_EXTERNAL_USER,
                "외부 사용자만 입력할 수 있습니다.");
    }

    public static ExternalProfileException invalidName() {
        return new ExternalProfileException(HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.INVALID_NAME,
                "이름을 입력해 주세요.");
    }

    public static ExternalProfileException invalidPhone() {
        return new ExternalProfileException(HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.INVALID_PHONE,
                "휴대전화번호 형식이 올바르지 않습니다.");
    }

    public static ExternalProfileException termsNotAgreed() {
        return new ExternalProfileException(HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.TERMS_NOT_AGREED,
                "약관에 동의해야 합니다.");
    }

    public static ExternalProfileException under14() {
        return new ExternalProfileException(HttpStatus.BAD_REQUEST, ExternalProfileErrorCode.UNDER_14,
                "만 14세 이상만 가입할 수 있습니다.");
    }

    public static ExternalProfileException alreadyCompleted() {
        return new ExternalProfileException(HttpStatus.CONFLICT, ExternalProfileErrorCode.PROFILE_ALREADY_COMPLETED,
                "이미 정보를 입력했습니다.");
    }

    public static ExternalProfileException phoneAlreadyRegistered() {
        return new ExternalProfileException(HttpStatus.CONFLICT, ExternalProfileErrorCode.PHONE_ALREADY_REGISTERED,
                "이미 다른 계정에서 사용한 휴대전화번호입니다.");
    }

    public static ExternalProfileException collectionClosed() {
        return new ExternalProfileException(HttpStatus.CONFLICT, ExternalProfileErrorCode.PROFILE_COLLECTION_CLOSED,
                "개인정보 수집 기간이 끝났습니다.");
    }

    public static ExternalProfileException unavailable() {
        return new ExternalProfileException(HttpStatus.SERVICE_UNAVAILABLE,
                ExternalProfileErrorCode.EXTERNAL_PROFILE_UNAVAILABLE,
                "지금은 정보를 저장할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
}
